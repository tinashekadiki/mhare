package zw.ac.uz.emhare.documentsreporting.document;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.Semaphore;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import zw.ac.uz.emhare.common.persistence.EmhareRevisionContext;
import zw.ac.uz.emhare.common.persistence.RegisterQuery;
import zw.ac.uz.emhare.common.support.SupportEvents;
import zw.ac.uz.emhare.documentsreporting.document.OfferLetterExportService.ExportFile;
import zw.ac.uz.emhare.documentsreporting.document.infrastructure.persistence.OfferLetterExportAuditRepository;
import zw.ac.uz.emhare.documentsreporting.document.infrastructure.persistence.model.OfferLetterExportAudit;

/**
 * Durable, caller-scoped export history. No credentials, file bytes or download URLs in the
 * queue. @author Tinashe K
 */
@Service
public class OfferLetterExportJobs {
  public record Job(
      UUID id,
      UUID intakeId,
      UUID programmeId,
      String format,
      String state,
      int completed,
      int total,
      Instant createdAt,
      Instant updatedAt,
      String detail,
      String filename,
      Instant expiresAt) {}

  public record Page(List<Job> items, long totalElements, long activeCount) {}

  record Entry(Job job, UUID owner, String storageVersion, String checksum, String sourceDigest) {}

  private static final String TABLE = "offer_letter_export_jobs";
  private static final String OWNED =
      " from "
          + TABLE
          + " where created_by_user_id=:actor and deleted_at is null and (expires_at is null or"
          + " expires_at>now())";
  private final JdbcClient db;
  private final OfferLetterExportService files;
  private final OfferLetterExportAuditRepository audits;
  private final Semaphore renderer = new Semaphore(1);
  private final Semaphore downloads = new Semaphore(2);
  private final TransactionTemplate transactions;

  public OfferLetterExportJobs(
      JdbcClient db,
      OfferLetterExportService files,
      OfferLetterExportAuditRepository audits,
      PlatformTransactionManager manager) {
    this.transactions = new TransactionTemplate(manager);
    this.db = db;
    this.files = files;
    this.audits = audits;
  }

  private Entry read(ResultSet row, int index) throws SQLException {
    var intake = row.getObject("intake_id", UUID.class);
    var programme = row.getObject("programme_id", UUID.class);
    var format = row.getString("format");
    var expires = row.getTimestamp("expires_at");
    Job job =
        new Job(
            row.getObject("id", UUID.class),
            intake,
            programme,
            format,
            row.getString("state"),
            row.getInt("completed"),
            row.getInt("total"),
            row.getTimestamp("created_at").toInstant(),
            row.getTimestamp("updated_at").toInstant(),
            row.getString("detail"),
            OfferLetterExportService.filename(intake, programme, format),
            expires == null ? null : expires.toInstant());
    return new Entry(
        job,
        row.getObject("created_by_user_id", UUID.class),
        row.getString("storage_version"),
        row.getString("checksum"),
        row.getString("source_digest"));
  }

  @Transactional
  public Job create(UUID actor, UUID intake, UUID programme, String format) {
    String normalized = format.toUpperCase(Locale.ROOT);
    if (!Set.of("MERGED_PDF", "ZIP").contains(normalized))
      throw new IllegalArgumentException("Choose MERGED_PDF or ZIP.");
    // Serialize admission to the bounded queue across overlapping instances.
    db.sql("select pg_advisory_xact_lock(70881171)").query((row, i) -> 1).single();
    var queued =
        db.sql(
                """
insert into offer_letter_export_jobs(id,intake_id,programme_id,format,created_by_user_id,modified_by_user_id)
select :id,:intake,:programme,:format,:actor,:actor
where (select count(*) from offer_letter_export_jobs where state in ('RUNNING','QUEUED'))<50
on conflict do nothing returning *
""")
            .param("actor", actor)
            .param("intake", intake)
            .param("programme", programme)
            .param("format", normalized)
            .param("id", UUID.randomUUID())
            .query(this::read)
            .optional()
            .orElseThrow(
                () ->
                    new ResponseStatusException(
                        HttpStatus.TOO_MANY_REQUESTS,
                        "An export is already running or the queue is full. Check Tasks."))
            .job();
    SupportEvents.job("offer.export", queued.id(), "QUEUED", null);
    return queued;
  }

  public Page list(UUID actor, int page, int size, String search) {
    var paging = RegisterQuery.page(page, size);
    String scope =
        OWNED
            + " and lower(concat_ws(' ','offer"
            + " letters',format,state,intake_id,programme_id,detail)) like :term escape '!'";
    String term = RegisterQuery.pattern(search.trim(), false);
    long total =
        db.sql("select count(*)" + scope)
            .param("actor", actor)
            .param("term", term)
            .query(Long.class)
            .single();
    long active =
        db.sql("select count(*)" + OWNED + " and state in ('QUEUED','RUNNING')")
            .param("actor", actor)
            .query(Long.class)
            .single();
    var rows =
        db.sql("select *" + scope + " order by created_at desc,id limit :size offset :offset")
            .param("actor", actor)
            .param("term", term)
            .param("size", size)
            .param("offset", paging.getOffset())
            .query(this::read)
            .list();
    return new Page(rows.stream().map(Entry::job).toList(), total, active);
  }

  private Entry find(UUID actor, UUID id) {
    return db.sql("select *" + OWNED + " and id=:id")
        .param("actor", actor)
        .param("id", id)
        .query(this::read)
        .optional()
        .orElseThrow(
            () ->
                new ResponseStatusException(
                    HttpStatus.NOT_FOUND, "Offer export unavailable or expired."));
  }

  public Job status(UUID actor, UUID id) {
    return find(actor, id).job();
  }

  public ExportFile download(UUID actor, UUID id) {
    var entry = find(actor, id);
    if (!entry.job().state().equals("SUCCEEDED"))
      throw new ResponseStatusException(HttpStatus.CONFLICT, "Offer export is not ready.");
    if (!downloads.tryAcquire())
      throw new ResponseStatusException(
          HttpStatus.TOO_MANY_REQUESTS, "Downloads are busy. Try again shortly.");
    try {
      return files.download(
          entry.job(), entry.storageVersion(), entry.checksum(), entry.sourceDigest());
    } finally {
      downloads.release();
    }
  }

  public ExportFile legacy(UUID actor, UUID intake, UUID programme, String format) {
    if (!renderer.tryAcquire()) throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS);
    try {
      var started = Instant.now();
      String normalized = "ZIP".equalsIgnoreCase(format) ? "ZIP" : "MERGED_PDF";
      var file = files.render(intake, programme, normalized, (n, total) -> {});
      EmhareRevisionContext.runAsBackgroundActor(
          actor, () -> audit(actor, intake, programme, normalized, started, file));
      return file;
    } finally {
      renderer.release();
    }
  }

  private void audit(
      UUID actor, UUID intake, UUID programme, String format, Instant started, ExportFile file) {
    var audit =
        new OfferLetterExportAudit(actor, intake, programme, format, file.documentCount(), started);
    audit.complete(file.checksumSha256(), Instant.now());
    audits.saveAndFlush(audit);
  }

  void process() {
    if (!renderer.tryAcquire()) return;
    try {
      db.sql(
              """
update offer_letter_export_jobs set state='RUNNING',updated_at=now(),version=version+1
where id=(select id from offer_letter_export_jobs where state='QUEUED' and deleted_at is null
  order by created_at,id limit 1 for update skip locked)
returning *
""")
          .query(this::read)
          .optional()
          .ifPresent(
              entry ->
                  EmhareRevisionContext.runAsBackgroundActor(entry.owner(), () -> generate(entry)));
    } finally {
      renderer.release();
    }
  }

  private void generate(Entry entry) {
    var job = entry.job();
    SupportEvents.job("offer.export", job.id(), "RUNNING", null);
    try {
      var file =
          files.render(
              job.intakeId(),
              job.programmeId(),
              job.format(),
              (done, total) -> {
                int changed =
                    db.sql(
                            "update offer_letter_export_jobs set"
                                + " completed=?,total=?,updated_at=now(),version=version+1 where"
                                + " id=? and state='RUNNING'")
                        .params(done, total, job.id())
                        .update();
                if (changed != 1) throw new IllegalStateException("Export claim lost.");
              });
      String objectVersion = files.store(job.id(), file);
      db.sql("update offer_letter_export_jobs set storage_version=?,updated_at=now() where id=?")
          .param(1, objectVersion)
          .param(2, job.id())
          .update();
      transactions.executeWithoutResult(
          transaction -> {
            int changed =
                db.sql(
                        """
update offer_letter_export_jobs set state='SUCCEEDED',checksum=?,source_digest=?,completed=total,
 updated_at=now(),expires_at=now()+interval '24 hours',version=version+1
 where id=? and state='RUNNING'
""")
                    .params(file.checksumSha256(), file.sourceDigest(), job.id())
                    .update();
            if (changed != 1) throw new IllegalStateException("Export claim lost.");
            audit(
                entry.owner(),
                job.intakeId(),
                job.programmeId(),
                job.format(),
                job.createdAt(),
                file);
          });
      SupportEvents.job("offer.export", job.id(), "FINISHED", null);
    } catch (RuntimeException problem) {
      String detail =
          problem instanceof OfferLetterExportService.ExportLimit
              ? problem.getMessage()
              : "Could not prepare the offer letters. Check the published letters and try again.";
      SupportEvents.job("offer.export", job.id(), "FAILED", problem);
      db.sql(
              "update offer_letter_export_jobs set"
                  + " state='FAILED',detail=?,updated_at=now(),expires_at=now()+interval '24"
                  + " hours',version=version+1 where id=? and state='RUNNING'")
          .params(detail, job.id())
          .update();
    }
  }

  @org.springframework.scheduling.annotation.Scheduled(fixedDelay = 60000)
  public void prune() {
    db.sql(
            """
update offer_letter_export_jobs set state='FAILED',detail='Export interrupted. Request it again.',
 updated_at=now(),expires_at=now()+interval '24 hours',version=version+1
 where state='RUNNING' and updated_at<now()-interval '15 minutes'
""")
        .update();
    for (var row :
        db.sql(
                "select * from offer_letter_export_jobs where expires_at<=now() order by expires_at"
                    + " limit 20")
            .query(this::read)
            .list()) {
      try {
        files.remove(row.job().id(), row.storageVersion());
      } catch (RuntimeException failure) {
        SupportEvents.job("offer.cleanup", row.job().id(), "RETRY", failure);
        continue;
      }
      db.sql("delete from offer_letter_export_jobs where id=? and expires_at<=now()")
          .param(row.job().id())
          .update();
    }
  }
}
