package zw.ac.uz.emhare.common.report;

import java.nio.charset.StandardCharsets;
import java.sql.*;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.IntConsumer;
import org.springframework.http.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.concurrent.DelegatingSecurityContextRunnable;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import zw.ac.uz.emhare.common.security.EmhareCurrentUserResolver;
import zw.ac.uz.emhare.common.security.RegistrationNumberLookup;
import zw.ac.uz.emhare.common.security.permission.PublicEndpoint;
import zw.ac.uz.emhare.common.support.SupportEvents;

/**
 * One bounded worker per owning service. Credentials never enter the durable cache. @author Tinashe
 * K
 */
public abstract class ReportRuns implements org.springframework.beans.factory.DisposableBean {
  public record Job(
      UUID id,
      String code,
      String title,
      String state,
      int completed,
      int total,
      String detail,
      Instant createdAt,
      Instant expiresAt,
      String filename) {}

  public record Page(List<Job> items, long totalElements, long activeCount) {}

  public record Files(String stem, byte[] pdf, byte[] csv, byte[] xlsx) {}

  private final JdbcClient database;
  private final EmhareCurrentUserResolver users;
  private final ThreadPoolExecutor worker =
      new ThreadPoolExecutor(
          1,
          1,
          0,
          TimeUnit.SECONDS,
          new ArrayBlockingQueue<>(8),
          Thread.ofPlatform().daemon().name("report-run-", 0).factory());
  private org.springframework.transaction.support.TransactionTemplate milestones;

  @org.springframework.beans.factory.annotation.Autowired
  public void configureProgress(
      org.springframework.transaction.PlatformTransactionManager transactions) {
    milestones = new org.springframework.transaction.support.TransactionTemplate(transactions);
    milestones.setPropagationBehavior(
        org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);
  }

  protected ReportRuns(JdbcClient database, EmhareCurrentUserResolver users) {
    this.database = database;
    this.users = users;
  }

  protected abstract Map<String, String> catalogue(Authentication actor);

  protected abstract Files render(
      UUID runId,
      Authentication actor,
      String code,
      Map<String, String> parameters,
      IntConsumer progress)
      throws Exception;

  protected String subject(Authentication actor, String code) {
    return actor.getName();
  }

  private static final String POLICY =
      "Requester only. The owning service checks each report's permissions.";
  private static final String FIELDS =
      "id,report_code,title,state,completed,detail,created_at,expires_at,filename";
  private static final String OWNED =
      " from report_runs where created_by_user_id=:actor and deleted_at is null and expires_at>now()";

  private UUID actorId(Authentication auth) {
    return users
        .fromAuthentication(auth)
        .orElseThrow(() -> new AccessDeniedException("Sign in required"))
        .auditUserId();
  }

  private Job read(ResultSet row, int index) throws SQLException {
    return new Job(
        row.getObject("id", UUID.class),
        row.getString("report_code"),
        row.getString("title"),
        row.getString("state"),
        row.getInt("completed"),
        4,
        row.getString("detail"),
        row.getTimestamp("created_at").toInstant(),
        row.getTimestamp("expires_at").toInstant(),
        row.getString("filename"));
  }

  @PublicEndpoint(POLICY)
  @PreAuthorize("isAuthenticated()")
  @GetMapping
  public Page history(
      Authentication actor,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "10") int size,
      @RequestParam(defaultValue = "") String search) {
    var codes = catalogue(actor).keySet();
    if (codes.isEmpty()) return new Page(List.of(), 0, 0);
    var base = OWNED + " and report_code in (:codes)";
    var match = "position(lower(:term) in lower(concat_ws(' ',title,report_code,state)))>0";
    int limit = Math.clamp(size, 1, 100);
    var args = Map.of("actor", actorId(actor), "codes", codes, "term", search.strip());
    var counts =
        database
            .sql(
                "select count(*) filter(where "
                    + match
                    + ") as matches,count(*) filter(where state in ('QUEUED','RUNNING')) as active"
                    + base)
            .params(args)
            .query()
            .singleRow();
    var jobs =
        database
            .sql(
                "select "
                    + FIELDS
                    + base
                    + " and "
                    + match
                    + " order by created_at desc,id limit :limit offset :offset")
            .params(args)
            .param("limit", limit)
            .param("offset", (long) Math.max(0, page) * limit)
            .query(this::read)
            .list();
    return new Page(
        jobs,
        ((Number) counts.get("matches")).longValue(),
        ((Number) counts.get("active")).longValue());
  }

  @PublicEndpoint(POLICY)
  @PreAuthorize("isAuthenticated()")
  @GetMapping("/{id}")
  public Job status(Authentication actor, @PathVariable UUID id) {
    var job =
        database
            .sql("select " + FIELDS + OWNED + " and id=:id")
            .param("actor", actorId(actor))
            .param("id", id)
            .query(this::read)
            .optional()
            .orElseThrow(
                () ->
                    new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Report expired or unavailable."));
    if (!catalogue(actor).containsKey(job.code()))
      throw new AccessDeniedException("Report access required.");
    return job;
  }

  @PublicEndpoint(POLICY)
  @PreAuthorize("isAuthenticated()")
  @PostMapping("/{code}")
  @ResponseStatus(HttpStatus.ACCEPTED)
  @RegistrationNumberLookup
  public Job start(
      Authentication actor, @PathVariable String code, @RequestBody Map<String, String> filters) {
    var title = catalogue(actor).get(code);
    if (title == null) throw new AccessDeniedException("Report access required.");
    var sorted = new TreeMap<>(Map.copyOf(filters));
    String parameters =
        sorted.entrySet().stream()
            .map(e -> encode(e.getKey()) + "=" + encode(e.getValue()))
            .collect(java.util.stream.Collectors.joining("&"));
    if (parameters.length() > 8192) throw new IllegalArgumentException("Narrow the filters.");
    var id = UUID.randomUUID();
    var job =
        database
            .sql(
                "insert into report_runs(id,subject,report_code,title,parameters,state,created_by_user_id,modified_by_user_id) values(:id,:subject,:code,:title,:params,'QUEUED',:actor,:actor) on conflict do nothing returning "
                    + FIELDS)
            .param("id", id)
            .param("subject", subject(actor, code))
            .param("actor", actorId(actor))
            .param("code", code)
            .param("title", title)
            .param("params", parameters)
            .query(this::read)
            .optional()
            .orElseThrow(
                () ->
                    new ResponseStatusException(
                        HttpStatus.CONFLICT, "This report is already running. Open Tasks."));
    try {
      worker.execute(
          new DelegatingSecurityContextRunnable(
              SupportEvents.correlated(() -> execute(actor, job, sorted))));
    } catch (RejectedExecutionException busy) {
      fail(id, "Queue full. Retry shortly.");
      throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Queue full.");
    }
    return job;
  }

  private static String encode(String value) {
    return java.net.URLEncoder.encode(value, StandardCharsets.UTF_8);
  }

  @PublicEndpoint(POLICY)
  @PreAuthorize("isAuthenticated()")
  @PostMapping("/{id}/retry")
  @RegistrationNumberLookup
  public Job retry(Authentication actor, @PathVariable UUID id) {
    var job = status(actor, id);
    if (!job.state().equals("FAILED"))
      throw new IllegalArgumentException("Only failed runs can be retried.");
    var params =
        database
            .sql("select parameters" + OWNED + " and id=:id")
            .param("actor", actorId(actor))
            .param("id", id)
            .query(String.class)
            .single();
    var filters = new HashMap<String, String>();
    if (!params.isEmpty())
      for (String param : params.split("&")) {
        var parts = param.split("=", 2);
        filters.put(
            java.net.URLDecoder.decode(parts[0], StandardCharsets.UTF_8),
            java.net.URLDecoder.decode(parts[1], StandardCharsets.UTF_8));
      }
    return start(actor, job.code(), filters);
  }

  private void execute(Authentication actor, Job job, Map<String, String> filters) {
    var id = job.id();
    try {
      IntConsumer progress =
          step ->
              milestones.executeWithoutResult(
                  ignored ->
                      database
                          .sql(
                              "update report_runs set state='RUNNING',completed=:step,updated_at=now(),version=version+1 where id=:id and state in ('QUEUED','RUNNING')")
                          .param("step", step)
                          .param("id", id)
                          .update());
      progress.accept(1);
      var files = render(id, actor, job.code(), filters, progress);
      database
          .sql(
              "update report_runs set state='SUCCEEDED',completed=4,filename=:name,pdf=:pdf,csv=:csv,xlsx=:xlsx,expires_at=now()+interval '30 minutes',updated_at=now(),version=version+1 where id=:id and state='RUNNING'")
          .param("name", files.stem())
          .param("pdf", files.pdf())
          .param("csv", files.csv())
          .param("xlsx", files.xlsx())
          .param("id", id)
          .update();
      SupportEvents.job("report.run", id, "FINISHED", null);
    } catch (Exception ex) {
      SupportEvents.job("report.run", id, "FAILED", ex);
      fail(
          id,
          ex instanceof LimitExceeded
              ? ex.getMessage()
              : "Generation failed. Check access and filters, then retry.");
    }
  }

  public static class LimitExceeded extends IllegalArgumentException {
    public LimitExceeded(String message) {
      super(message);
    }
  }

  private void fail(UUID id, String reason) {
    database
        .sql(
            "update report_runs set state='FAILED',detail=:reason,updated_at=now(),version=version+1 where id=:id and state in ('QUEUED','RUNNING')")
        .param("reason", reason)
        .param("id", id)
        .update();
  }

  @PublicEndpoint(POLICY)
  @PreAuthorize("isAuthenticated()")
  @GetMapping("/{id}/{format:pdf|xlsx|csv}")
  public ResponseEntity<byte[]> file(
      Authentication actor, @PathVariable UUID id, @PathVariable String format) {
    var job = status(actor, id);
    var type =
        switch (format) {
          case "pdf" -> "application/pdf";
          case "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
          case "csv" -> "text/csv;charset=UTF-8";
          default -> throw new IllegalArgumentException("Invalid format.");
        };
    byte[] body =
        database
            .sql(
                "select "
                    + format
                    + OWNED
                    + " and id=:id and subject=:subject and state='SUCCEEDED'")
            .param("actor", actorId(actor))
            .param("id", id)
            .param("subject", subject(actor, job.code()))
            .query(byte[].class)
            .optional()
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    return ResponseEntity.ok()
        .cacheControl(CacheControl.noStore())
        .contentType(MediaType.parseMediaType(type))
        .header(
            HttpHeaders.CONTENT_DISPOSITION,
            ContentDisposition.attachment()
                .filename(job.filename() + "." + format, StandardCharsets.UTF_8)
                .build()
                .toString())
        .body(body);
  }

  @Scheduled(fixedDelay = 60000)
  public void prune() {
    database
        .sql(
            "update report_runs set state='FAILED',detail='Processing interrupted. Retry the report.',updated_at=now(),version=version+1 where state in ('QUEUED','RUNNING') and updated_at<now()-interval '10 minutes'")
        .update();
    database.sql("delete from report_runs where expires_at<=now()").update();
  }

  @Override
  public void destroy() {
    worker.shutdownNow();
  }
}
