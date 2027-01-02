package zw.ac.uz.emhare.admissions.reporting.infrastructure.persistence;

import java.time.Instant;
import java.util.*;
import java.util.stream.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;
import zw.ac.uz.emhare.admissions.reporting.application.*;
import zw.ac.uz.emhare.admissions.reporting.application.AdmissionsOperationalReport.*;
import zw.ac.uz.emhare.common.persistence.RegisterQuery;

/**
 * Temporary report projections scoped by authenticated subject and report family. @author Tinashe K
 */
@Repository
public class AdmissionsReportSnapshots {
  private final JdbcTemplate db;
  private final ObjectMapper json;

  public AdmissionsReportSnapshots(JdbcTemplate db, ObjectMapper json) {
    this.db = db;
    this.json = json;
  }

  public record Job(
      UUID id, String state, String format, String detail, AdmissionsPipelineReportQuery filters) {
    public Job(UUID id, String state, String format, String detail) {
      this(id, state, format, detail, null);
    }
  }

  public record Task(
      UUID id,
      AdmissionsReportCode reportCode,
      String label,
      String state,
      String format,
      String filename,
      String detail,
      Instant createdAt,
      Instant updatedAt,
      Instant expiresAt) {}

  public record TaskPage(List<Task> items, long totalElements, long activeCount) {}

  /**
   * Join the small authorized catalogue before counting or reading any task metadata. Payloads,
   * filters and report rows remain behind the individual job endpoints.
   */
  public TaskPage history(
      String owner,
      List<AdmissionsReportDefinition> reports,
      Set<String> formats,
      int page,
      int size,
      String search) {
    var paging = RegisterQuery.page(page, size);
    String[] codes = reports.stream().map(item -> item.code().name()).toArray(String[]::new);
    String[] titles =
        reports.stream().map(AdmissionsReportDefinition::title).toArray(String[]::new);
    String[] allowedFormats = formats.toArray(String[]::new);
    String source =
        """
        from admissions_report_jobs j
        join unnest(?::text[], ?::text[]) as permitted(code,title) on permitted.code=j.report_code
        where j.owner_subject=? and j.deleted_at is null and j.expires_at>now()
          and (j.format is null or j.format=any(?::text[]))
        """;
    String label =
        "case when starts_with(j.format,'D_') then 'Detailed admissions export' else"
            + " permitted.title end";
    String matching =
        "lower(concat_ws(' ', "
            + label
            + ",replace(j.report_code,'_',' '),j.filename,j.format,j.state,case when j.format is"
            + " null then 'snapshot' else 'export' end)) like ? escape '!'";
    String pattern = RegisterQuery.pattern(search.strip(), false);
    var counts =
        db.queryForMap(
            "select count(*) filter(where "
                + matching
                + ") total, count(*) filter(where j.state in ('RUNNING','QUEUED')) active "
                + source,
            pattern,
            codes,
            titles,
            owner,
            allowedFormats);
    var items =
        db.query(
            "select j.id,j.report_code,"
                + label
                + " label,j.state,j.format,j.filename,j.failure,j.created_at,j.updated_at,j.expires_at"
                + " "
                + source
                + " and "
                + matching
                + " order by j.created_at desc,j.id desc limit ? offset ?",
            (row, n) ->
                new Task(
                    row.getObject("id", UUID.class),
                    AdmissionsReportCode.valueOf(row.getString("report_code")),
                    row.getString("label"),
                    row.getString("state"),
                    row.getString("format"),
                    row.getString("filename"),
                    row.getString("failure"),
                    row.getTimestamp("created_at").toInstant(),
                    row.getTimestamp("updated_at").toInstant(),
                    row.getTimestamp("expires_at").toInstant()),
            codes,
            titles,
            owner,
            allowedFormats,
            pattern,
            paging.getPageSize(),
            paging.getOffset());
    return new TaskPage(items, (long) counts.get("total"), (long) counts.get("active"));
  }

  private static final String ACCESS =
      " where id=? and owner_subject=? and report_code=? and expires_at>clock_timestamp() and"
          + " deleted_at is null";

  public Job create(String owner, AdmissionsReportCode code, String format) {
    return create(owner, code, format, null);
  }

  public Job create(
      String owner,
      AdmissionsReportCode code,
      String format,
      AdmissionsPipelineReportQuery filters) {
    return create(UUID.randomUUID(), owner, code, format, filters);
  }

  public Job create(
      UUID id,
      String owner,
      AdmissionsReportCode code,
      String format,
      AdmissionsPipelineReportQuery filters) {
    db.update(
        "insert into admissions_report_jobs(id,owner_subject,report_code,format,state,metadata)"
            + " values(?,?,?,?,'QUEUED',?::jsonb)",
        id,
        owner,
        code.name(),
        format,
        filters == null ? null : json.writeValueAsString(Map.of("filters", filters)));
    return new Job(id, "QUEUED", format, null, filters);
  }

  public boolean running(UUID id) {
    return db.update(
            "update admissions_report_jobs set state='RUNNING',updated_at=now(),version=version+1"
                + " where id=(select id from admissions_report_jobs where id=? and state='QUEUED'"
                + " and expires_at>now() for update skip locked)",
            id)
        == 1;
  }

  public void fail(UUID id, String message) {
    db.update(
        "update admissions_report_jobs set"
            + " state='FAILED',failure=?,updated_at=now(),version=version+1 where id=? and state in"
            + " ('QUEUED','RUNNING')",
        message,
        id);
  }

  public void prune() {
    db.update("delete from admissions_report_jobs where expires_at<=now()");
    db.update(
        "update admissions_report_jobs set state='FAILED',failure='Processing was interrupted. Run"
            + " the report again.',updated_at=now(),version=version+1 where state in"
            + " ('QUEUED','RUNNING') and updated_at < now()-interval '10 minutes'");
  }

  private static ResponseStatusException missing() {
    return new ResponseStatusException(HttpStatus.NOT_FOUND, "Report unavailable or expired.");
  }

  public Job status(UUID id, String owner, AdmissionsReportCode code) {
    return db
        .query(
            "select state,format,failure,metadata->'filters' from admissions_report_jobs" + ACCESS,
            (rs, n) -> {
              String filters = rs.getString(4);
              return new Job(
                  id,
                  rs.getString(1),
                  rs.getString(2),
                  rs.getString(3),
                  filters == null
                      ? null
                      : json.readValue(filters, AdmissionsPipelineReportQuery.class));
            },
            id,
            owner,
            code.name())
        .stream()
        .findFirst()
        .orElseThrow(AdmissionsReportSnapshots::missing);
  }

  public void saveFile(UUID id, AdmissionsDetailedExport export) {
    db.update(
        "update admissions_report_jobs set"
            + " state='SUCCEEDED',filename=?,content_type=?,payload=?,updated_at=now(),version=version+1"
            + " where id=? and state='RUNNING'",
        export.fileName(),
        export.contentType(),
        export.content(),
        id);
  }

  public AdmissionsDetailedExport file(UUID id, String owner, AdmissionsReportCode code) {
    return db
        .query(
            "select payload,content_type,filename from admissions_report_jobs"
                + ACCESS
                + " and state='SUCCEEDED' and payload is not null",
            (rs, n) ->
                new AdmissionsDetailedExport(rs.getBytes(1), rs.getString(2), rs.getString(3)),
            id,
            owner,
            code.name())
        .stream()
        .findFirst()
        .orElseThrow(AdmissionsReportSnapshots::missing);
  }

  private static boolean aggregated(AdmissionsReportCode code) {
    return Set.of(
            AdmissionsReportCode.APPLICATION_DEMAND,
            AdmissionsReportCode.EXECUTIVE_STATISTICS,
            AdmissionsReportCode.ADMISSIONS_ANALYSIS)
        .contains(code);
  }

  public void add(UUID id, AdmissionsReportCode code, List<List<String>> rows) {
    db.batchUpdate(
        "insert into admissions_report_cells(job_id,cells,partial) values(?,?,?)",
        rows,
        100,
        (s, row) -> {
          s.setObject(1, id);
          s.setArray(2, s.getConnection().createArrayOf("text", row.toArray()));
          s.setBoolean(3, aggregated(code));
        });
  }

  /** Sums one amount column of a payments snapshot per currency (1-based cell positions). */
  private String currencyTotals(UUID id, int amount, int currency) {
    var totals = new java.util.TreeMap<String, java.math.BigDecimal>();
    db.query(
        "select cells["
            + currency
            + "],sum(cells["
            + amount
            + "]::numeric) from admissions_report_cells where job_id=? and cells["
            + amount
            + "]<>'' group by 1",
        (org.springframework.jdbc.core.RowCallbackHandler)
            rs -> totals.put(rs.getString(1), rs.getBigDecimal(2)),
        id);
    return format(totals);
  }

  private String baseTotal(UUID id) {
    var total =
        db.queryForObject(
            "select sum(cells[12]::numeric) from admissions_report_cells where job_id=? and"
                + " cells[12]<>''",
            java.math.BigDecimal.class,
            id);
    return total == null ? "0.00" : format(new java.util.TreeMap<>(Map.of("USD", total)));
  }

  private static String format(Map<String, java.math.BigDecimal> totals) {
    if (totals.isEmpty()) return "0.00";
    return totals.entrySet().stream()
        .map(
            entry ->
                entry.getKey()
                    + " "
                    + String.format(java.util.Locale.ROOT, "%,.2f", entry.getValue()))
        .collect(Collectors.joining(" · "));
  }

  public void complete(
      UUID id,
      AdmissionsOperationalReport layout,
      long applications,
      long applicants,
      boolean unavailable) {
    var code = layout.definition().code();
    var chart = new ArrayList<ChartPoint>();
    if (aggregated(code)) {
      boolean demand = code == AdmissionsReportCode.APPLICATION_DEMAND;
      boolean executive = code == AdmissionsReportCode.EXECUTIVE_STATISTICS;
      String sums =
          IntStream.rangeClosed(3, layout.columns().size())
              .mapToObj(
                  index ->
                      unavailable && executive && index == 8
                          ? "'Unavailable'"
                          : "sum(cells[" + index + "]::bigint)::text")
              .collect(Collectors.joining(","));
      String groups = demand ? "split_part(cells[1],' · ',1)" : "cells[1],cells[2]";
      db.update(
          "insert into admissions_report_cells(job_id,cells,partial) select ?,array["
              + " (array_agg(cells[1] order by id))[1], (array_agg(cells[2] order by id))[1],"
              + sums
              + "],false from admissions_report_cells where job_id=? and partial group by "
              + groups
              + " order by "
              + groups,
          id,
          id);
      db.update("delete from admissions_report_cells where job_id=? and partial", id);
      String label = demand ? "split_part(cells[1],' · ',1)" : "cells[2]";
      String count = executive ? "cells[6]::bigint" : "cells[5]::bigint";
      String scope = demand ? "" : " and cells[1]='Programme'";
      chart.addAll(
          db.query(
              "select "
                  + label
                  + ","
                  + count
                  + " from admissions_report_cells where job_id=?"
                  + scope
                  + " order by 2 desc,1 limit 20",
              (rs, n) ->
                  new ChartPoint(
                      rs.getString(1),
                      rs.getLong(2),
                      demand ? "Programme choices" : executive ? "Accepted" : "Choices"),
              id));
    }
    var count =
        db.queryForObject(
            "select count(*) from admissions_report_cells where job_id=?", Long.class, id);
    var metrics =
        code == AdmissionsReportCode.INTAKE_MOVEMENTS
            ? List.of(new Metric("Movements", count.toString()))
            : code == AdmissionsReportCode.PAYMENTS_RECEIVED
                ? List.of(
                    new Metric("Payments", count.toString()),
                    new Metric("Applications", Long.toString(applications)),
                    new Metric("Total received", currencyTotals(id, 10, 11)),
                    new Metric("Total (base currency)", baseTotal(id)))
                : List.of(
                    new Metric("Applications", Long.toString(applications)),
                    new Metric("Applicants", Long.toString(applicants)),
                    new Metric("Report rows", count.toString()));
    var notes = new ArrayList<>(layout.notes());
    if (unavailable) notes.add("Student Records is unavailable. Registered totals are withheld.");
    var result =
        new AdmissionsOperationalReport(
            layout.definition(),
            layout.generatedAt(),
            metrics,
            layout.columns(),
            List.of(),
            chart,
            notes);
    db.update(
        "update admissions_report_jobs set"
            + " metadata=coalesce(metadata,'{}'::jsonb)||?::jsonb,state='SUCCEEDED',updated_at=clock_timestamp(),version=version+1"
            + " where id=? and state='RUNNING'",
        json.writeValueAsString(result),
        id);
  }

  public Results page(
      UUID id, String owner, AdmissionsReportCode code, Map<String, String> params) {
    var metadata =
        db
            .query(
                "select metadata-'filters' from admissions_report_jobs"
                    + ACCESS
                    + " and state='SUCCEEDED' and metadata is not null",
                (rs, n) -> json.readValue(rs.getString(1), AdmissionsOperationalReport.class),
                id,
                owner,
                code.name())
            .stream()
            .findFirst()
            .orElseThrow(AdmissionsReportSnapshots::missing);
    var page =
        RegisterQuery.page(
            Integer.parseInt(params.getOrDefault("page", "0")),
            Integer.parseInt(params.getOrDefault("size", "25")));
    // Earlier snapshots may still contain the internal applicant number. Exclude it from
    // columns, searches and rows before serving the register or preparing an export.
    boolean applicantRegister = code == AdmissionsReportCode.APPLICANT_REGISTERS;
    // Older jobs stored a separate row per overlapping register, with the application
    // number in cells[2]. Collapse these before filtering, counting or paging.
    boolean legacyRegister =
        applicantRegister && metadata.columns().getFirst().key().equals("register");
    var visible =
        IntStream.range(0, metadata.columns().size())
            .filter(index -> !legacyRegister || index != 0)
            .filter(index -> !"applicantNumber".equals(metadata.columns().get(index).key()))
            .boxed()
            .toList();
    var columns = visible.stream().map(metadata.columns()::get).toList();
    var fields = IntStream.range(0, visible.size()).mapToObj(Integer::toString).toList();
    var query = RegisterQuery.sql(fields, params);
    var projection =
        fields.stream()
            .map(key -> "cells[" + (visible.get(Integer.parseInt(key)) + 1) + "] c" + key)
            .collect(Collectors.joining(","));
    String source =
        " from (select "
            + (legacyRegister ? "distinct on (cells[2]) " : "")
            + "id report_id,"
            + projection
            + " from admissions_report_cells where job_id=? and not partial"
            + (legacyRegister ? " order by cells[2],id" : "")
            + ") d where true "
            + query.where();
    var args = new ArrayList<Object>();
    args.add(id);
    args.addAll(query.values());
    long count = db.queryForObject("select count(*)" + source, Long.class, args.toArray());
    String order = applicantRegister ? " order by c1,c0,report_id" : " order by report_id";
    if (params.containsKey("sort")) {
      String key = "c" + params.get("sort");
      String direction =
          params.getOrDefault("direction", "asc").equalsIgnoreCase("desc") ? " desc" : " asc";
      order =
          " order by case when "
              + key
              + " ~ '^-?[0-9]+([.][0-9]+)?$' then "
              + key
              + "::numeric end"
              + direction
              + ", lower("
              + key
              + ")"
              + direction
              + ",report_id";
    }
    args.add(page.getPageSize());
    args.add(page.getOffset());
    var cells =
        fields.stream().map(key -> "c" + key).collect(Collectors.joining(",", "array[", "]"));
    var rows =
        db.query(
            "select " + cells + source + order + " limit ? offset ?",
            (rs, n) -> List.of((String[]) rs.getArray(1).getArray()),
            args.toArray());
    return new Results(
        metadata.definition(),
        metadata.generatedAt(),
        applicantRegister
            ? metadata.metrics().stream()
                .filter(metric -> !metric.label().equals("Report rows"))
                .toList()
            : metadata.metrics(),
        columns,
        rows,
        metadata.chart(),
        legacyRegister ? List.of() : metadata.notes(),
        count);
  }
}
