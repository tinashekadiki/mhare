package zw.ac.uz.emhare.academicsetup.catalogueimport;

import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;
import zw.ac.uz.emhare.academicsetup.catalogueimport.CatalogueImportService.*;
import zw.ac.uz.emhare.common.persistence.EmhareRevisionContext;
import zw.ac.uz.emhare.common.support.SupportEvents;

/**
 * A lease guards each execution, including the transaction that publishes its results. @author
 * Tinashe K
 */
@Component
public class CatalogueImportWorker {
  private final JdbcTemplate db;
  private final ObjectMapper json;
  private final CatalogueImportService imports;
  private final ProgrammeDurationCorrection corrections;
  private final TransactionTemplate transaction;
  private final TransactionTemplate checkpoint;

  private record Work(
      UUID id,
      UUID claim,
      UUID actor,
      String dataset,
      String filename,
      byte[] file,
      Mode mode,
      String digest,
      UUID scope,
      boolean root,
      boolean skip) {}

  public CatalogueImportWorker(
      JdbcTemplate db,
      ObjectMapper json,
      CatalogueImportService imports,
      ProgrammeDurationCorrection corrections,
      PlatformTransactionManager manager) {
    this.db = db;
    this.json = json;
    this.imports = imports;
    this.corrections = corrections;
    transaction = new TransactionTemplate(manager);
    checkpoint = new TransactionTemplate(manager);
    checkpoint.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
  }

  public void runNext() {
    var claimed =
        db.query(
            """
update catalogue_import_jobs set claim_id=gen_random_uuid(), state='RUNNING',updated_at=clock_timestamp(),
   completed=0,total=0,attempts=attempts+1,version=version+1
where id=(select id from catalogue_import_jobs where deleted_at is null and
  (state='QUEUED' or (state='RUNNING' and attempts<3 and updated_at<now()-interval '10 minutes'))
  order by created_at,id limit 1 for update skip locked)
returning id,claim_id,created_by_user_id,dataset,filename,contents,mode,digest,scope_id,root_only,skip_existing_codes
""",
            (rs, i) ->
                new Work(
                    rs.getObject(1, UUID.class),
                    rs.getObject(2, UUID.class),
                    rs.getObject(3, UUID.class),
                    rs.getString(4),
                    rs.getString(5),
                    rs.getBytes(6),
                    Mode.valueOf(rs.getString(7)),
                    rs.getString(8),
                    rs.getObject(9, UUID.class),
                    rs.getBoolean(10),
                    rs.getBoolean(11)));
    claimed.forEach(
        work -> EmhareRevisionContext.runAsBackgroundActor(work.actor(), () -> execute(work)));
  }

  private void publishProgress(Work work, int completed, int total) {
    checkpoint.executeWithoutResult(
        tx -> {
          int updated =
              db.update(
                  """
update catalogue_import_jobs set completed=?,total=?,updated_at=clock_timestamp(),version=version+1
where id=? and claim_id=? and state='RUNNING'
""",
                  completed,
                  total,
                  work.id(),
                  work.claim());
          requireClaim(updated);
        });
  }

  private void execute(Work work) {
    SupportEvents.job("catalogue.import", work.id(), "RUNNING", null);
    try {
      var progress =
          new CatalogueProgress((completed, total) -> publishProgress(work, completed, total));
      if (work.mode() == Mode.PREVIEW) {
        // Validation has its own rollback-only transaction. Only its snapshot may commit.
        var result = process(work, progress);
        transaction.executeWithoutResult(tx -> complete(work, result));
      } else {
        transaction.executeWithoutResult(tx -> complete(work, process(work, progress)));
      }
      SupportEvents.job("catalogue.import", work.id(), "FINISHED", null);
    } catch (RuntimeException failure) {
      SupportEvents.job("catalogue.import", work.id(), "FAILED", failure);
      var message = "Processing failed. No records were saved. Preview the file again.";
      if (failure instanceof IllegalArgumentException || failure instanceof IllegalStateException)
        message = Objects.toString(failure.getMessage(), message);
      db.update(
          """
update catalogue_import_jobs set state='FAILED',detail=?,contents=null,claim_id=null,
  version=version+1,updated_at=clock_timestamp(),expires_at=clock_timestamp()+interval '24 hours'
  where id=? and claim_id=? and state='RUNNING'
""",
          message,
          work.id(),
          work.claim());
    }
  }

  private Result process(Work work, CatalogueProgress progress) {
    if (CatalogueImportJobs.CORRECTIONS.equals(work.dataset()))
      return corrections.review(work.filename(), work.file(), work.mode(), work.digest(), progress);
    return imports.process(
        CatalogueImportJobs.DATASETS.get(work.dataset()),
        work.filename(),
        work.file(),
        work.mode(),
        work.digest(),
        work.scope(),
        work.root(),
        work.skip(),
        progress);
  }

  private static void requireClaim(int updated) {
    if (updated != 1) throw new IllegalStateException("The import claim expired.");
  }

  private void complete(Work work, Result result) {
    boolean canSkip = result.errors().stream().anyMatch(RowIssue::existingCode);
    requireClaim(
        db.update(
            """
update catalogue_import_jobs set state='SUCCEEDED',completed=total,digest=?,row_count=?,sample_count=?,
  error_count=?,skipped_count=?,can_skip=?,claim_id=null,
  contents=case when mode='PREVIEW' then contents end,
  version=version+1,updated_at=clock_timestamp(),expires_at=clock_timestamp()+interval '24 hours'
  where id=? and claim_id=? and state='RUNNING'
""",
            result.digest(),
            result.rowCount(),
            result.sample().size(),
            result.errors().size(),
            result.skipped().size(),
            canSkip,
            work.id(),
            work.claim()));
    saveRows(work, "sample", result.sample());
    saveRows(work, "errors", result.errors());
    saveRows(work, "skipped", result.skipped());
  }

  private void saveRows(Work work, String section, List<?> rows) {
    if (rows.isEmpty()) return;
    db.update(
        """
insert into catalogue_import_rows(job_id,section,entry,created_by_user_id,modified_by_user_id)
select ?,?,value,?,? from jsonb_array_elements(cast(? as jsonb)) with ordinality order by ordinality
""",
        work.id(),
        section,
        work.actor(),
        work.actor(),
        json.writeValueAsString(rows));
  }

  public void prune() {
    db.update(
        """
update catalogue_import_jobs set state='FAILED',detail='Processing was interrupted. Preview the file again.',
   contents=null,claim_id=null,updated_at=clock_timestamp(),version=version+1,expires_at=now()+interval '24 hours'
   where state='RUNNING' and attempts>=3 and updated_at<now()-interval '10 minutes'
""");
    db.update(
        "delete from catalogue_import_jobs where id in (select id from catalogue_import_jobs where"
            + " expires_at<=now() limit 50 for update skip locked)");
  }
}
