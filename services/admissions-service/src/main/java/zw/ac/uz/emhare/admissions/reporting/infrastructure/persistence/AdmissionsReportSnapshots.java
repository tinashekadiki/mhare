package zw.ac.uz.emhare.admissions.reporting.infrastructure.persistence;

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

  public record Job(UUID id, String state, String format, String detail) {}

  private static final String ACCESS =
      " where id=? and owner_subject=? and report_code=? and expires_at>clock_timestamp() and"
          + " deleted_at is null";

  public Job create(String owner, AdmissionsReportCode code, String format) {
    UUID id = UUID.randomUUID();
    db.update(
        "insert into admissions_report_jobs(id,owner_subject,report_code,format,state)"
            + " values(?,?,?,?,'QUEUED')",
        id,
        owner,
        code.name(),
        format);
    return new Job(id, "QUEUED", format, null);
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
            "select state,format,failure from admissions_report_jobs" + ACCESS,
            (rs, n) -> new Job(id, rs.getString(1), rs.getString(2), rs.getString(3)),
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
            + " metadata=?::jsonb,state='SUCCEEDED',updated_at=clock_timestamp(),version=version+1"
            + " where id=? and state='RUNNING'",
        json.writeValueAsString(result),
        id);
  }

  public Results page(
      UUID id, String owner, AdmissionsReportCode code, Map<String, String> params) {
    var metadata =
        db
            .query(
                "select metadata from admissions_report_jobs"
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
    var fields = IntStream.range(0, metadata.columns().size()).mapToObj(Integer::toString).toList();
    var query = RegisterQuery.sql(fields, params);
    var projection =
        fields.stream()
            .map(key -> "cells[" + (Integer.parseInt(key) + 1) + "] c" + key)
            .collect(Collectors.joining(","));
    String source =
        " from (select cells,id report_id,"
            + projection
            + " from admissions_report_cells where job_id=? and not partial) d where true "
            + query.where();
    var args = new ArrayList<Object>();
    args.add(id);
    args.addAll(query.values());
    long count = db.queryForObject("select count(*)" + source, Long.class, args.toArray());
    String order =
        code == AdmissionsReportCode.APPLICANT_REGISTERS
            ? " order by c0,c3,report_id"
            : " order by report_id";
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
    var rows =
        db.query(
            "select cells" + source + order + " limit ? offset ?",
            (rs, n) -> List.of((String[]) rs.getArray(1).getArray()),
            args.toArray());
    return new Results(
        metadata.definition(),
        metadata.generatedAt(),
        metadata.metrics(),
        metadata.columns(),
        rows,
        metadata.chart(),
        metadata.notes(),
        count);
  }
}
