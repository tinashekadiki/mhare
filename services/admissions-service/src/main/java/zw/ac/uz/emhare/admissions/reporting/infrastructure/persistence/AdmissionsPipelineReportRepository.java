package zw.ac.uz.emhare.admissions.reporting.infrastructure.persistence;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;
import zw.ac.uz.emhare.admissions.reporting.application.AdmissionsPipelineFilterOptions;
import zw.ac.uz.emhare.admissions.reporting.application.AdmissionsPipelineReport;
import zw.ac.uz.emhare.admissions.reporting.application.AdmissionsPipelineReport.*;
import zw.ac.uz.emhare.admissions.reporting.application.AdmissionsPipelineReport.FilterOption;
import zw.ac.uz.emhare.admissions.reporting.application.AdmissionsPipelineReportQuery;
import zw.ac.uz.emhare.common.persistence.RegisterQuery;

/** Read-only reporting projection over Admissions-owned tables. @author Tinashe K */
@Repository
public class AdmissionsPipelineReportRepository {

  private static final String REPORT_SELECT =
      """
      SELECT application_record.id AS application_id,
             applicant.id AS applicant_id,
             application_record.status AS application_status,
             application_record.payment_required,
             application_record.payment_confirmed_at,
             application_record.payment_override_by_user_id,
             application_record.intake_id,
             application_record.intake_code,
             application_record.intake_name,
             application_type.id AS application_type_id,
             application_type.code AS application_type_code,
             application_type.name AS application_type_name,
             applicant.applicant_category_code,
             applicant.gender_code,
             programme_choice.id AS choice_id,
             programme_choice.choice_rank,
             programme_choice.programme_id,
             programme_choice.programme_code,
             programme_choice.programme_name,
             programme_choice.owning_academic_unit_name
        FROM applications application_record
        JOIN applicants applicant
          ON applicant.id = application_record.applicant_id
        JOIN application_types application_type
          ON application_type.id = application_record.application_type_id
        LEFT JOIN application_programme_choices programme_choice
          ON programme_choice.application_id = application_record.id
         AND programme_choice.deleted_at IS NULL
       WHERE application_record.deleted_at IS NULL
      """;

  private static final RowMapper<AdmissionsPipelineReportRow> REPORT_ROW_MAPPER =
      AdmissionsPipelineReportRepository::mapReportRow;

  private final JdbcTemplate jdbcTemplate;

  public AdmissionsPipelineReportRepository(JdbcTemplate jdbcTemplate) {
    this.jdbcTemplate = jdbcTemplate;
  }

  public List<AdmissionsPipelineReportRow> findReportRows(AdmissionsPipelineReportQuery query) {
    StringBuilder sql = new StringBuilder(REPORT_SELECT);
    List<Object> arguments = new ArrayList<>();
    appendUuidFilter(sql, arguments, "application_record.intake_id", query.intakeId());
    appendUuidFilter(
        sql, arguments, "application_record.application_type_id", query.applicationTypeId());
    appendTextFilter(sql, arguments, "applicant.applicant_category_code", query.categoryCode());
    appendTextFilter(sql, arguments, "applicant.gender_code", query.genderCode());
    appendUuidFilter(sql, arguments, "programme_choice.programme_id", query.programmeId());
    sql.append(" ORDER BY application_record.id, programme_choice.choice_rank");
    return jdbcTemplate.query(sql.toString(), REPORT_ROW_MAPPER, arguments.toArray());
  }

  // Restrict qualification aggregation to the current application page. Programme choices have
  // already been aggregated, so additional subjects and repeat sittings cannot duplicate them.
  private static final String DETAILED_PAGE =
      """
      WITH page AS MATERIALIZED (%s LIMIT 100 OFFSET ?),
      sittings AS (
        SELECT s.application_id, s.id, s.level, s.year_written, s.created_at,
               concat_ws(chr(10),
                 nullif(concat_ws(' · ',
                   CASE WHEN s.level NOT IN ('O_LEVEL','A_LEVEL')
                        THEN initcap(replace(coalesce(s.award_type_code,s.level),'_',' ')) END,
                   s.year_written::text,
                   CASE WHEN s.verification_status='REJECTED' THEN 'Rejected' END), ''),
                 nullif(s.qualification_name,''),
                 CASE WHEN s.level NOT IN ('O_LEVEL','A_LEVEL') THEN nullif(s.institution_name,'') END,
                 string_agg(
                    concat_ws(' ', nullif(r.subject_name_snapshot,''),nullif(r.grade,''),
                       '(' || trim_scale(r.mark)::text || ')',
                       CASE WHEN r.result_status='REJECTED' THEN '[Rejected]' END),
                    chr(10) ORDER BY r.subject_name_snapshot,r.created_at,r.id)
                    FILTER (WHERE r.id IS NOT NULL)) AS details
          FROM page p
          JOIN applicant_qualification_sittings s ON s.application_id=p.application_id AND s.deleted_at IS NULL
          LEFT JOIN applicant_qualification_results r ON r.qualification_sitting_id=s.id AND r.deleted_at IS NULL
         GROUP BY s.id
      ), qualifications AS (
        SELECT application_id,
          string_agg(details, chr(10) ORDER BY year_written,created_at,id) FILTER (WHERE level='O_LEVEL') AS o_level,
          string_agg(details, chr(10) ORDER BY year_written,created_at,id) FILTER (WHERE level='A_LEVEL') AS a_level,
          string_agg(details, chr(10) ORDER BY year_written,created_at,id) FILTER (WHERE level NOT IN ('O_LEVEL','A_LEVEL')) AS other_awards
        FROM sittings GROUP BY application_id
      )
      SELECT p.*, q.o_level, q.a_level, q.other_awards
      FROM page p LEFT JOIN qualifications q ON q.application_id=p.application_id
      ORDER BY p.last_name, p.first_name, p.application_number, p.application_id
      """;

  public List<AdmissionsDetailedExportRow> findDetailedExportRows(
      AdmissionsPipelineReportQuery query) {
    StringBuilder sql =
        new StringBuilder(
            """
SELECT application_record.id AS application_id,
       applicant.last_name, applicant.first_name,
       application_record.application_number,
       application_record.submitted_at,
       application_record.status AS application_status,
       CASE
         WHEN NOT application_record.payment_required THEN 'NOT_REQUIRED'
         WHEN application_record.payment_confirmed_at IS NOT NULL THEN 'PAID'
         WHEN application_record.payment_override_by_user_id IS NOT NULL THEN 'WAIVED'
         ELSE 'PENDING'
       END AS payment_status,
       application_record.intake_code,
       application_record.intake_name,
       application_type.code AS application_type_code,
       application_type.name AS application_type_name,
       applicant.applicant_number,
       TRIM(CONCAT_WS(' ', applicant.first_name,
            NULLIF(TRIM(applicant.middle_names), ''), applicant.last_name)) AS applicant_name,
       applicant.primary_email,
       applicant.primary_phone,
       applicant.applicant_category_code,
       applicant.gender_code,
       application_record.calculated_total_points,
       COALESCE(STRING_AGG(
           programme_choice.choice_rank || '. '
           || COALESCE(programme_choice.programme_code, programme_choice.programme_id::text)
           || ' - ' || COALESCE(programme_choice.programme_name, 'Unnamed Programme'),
           ' | ' ORDER BY programme_choice.choice_rank
       ) FILTER (WHERE programme_choice.id IS NOT NULL), '') AS programme_choices
  FROM applications application_record
  JOIN applicants applicant ON applicant.id = application_record.applicant_id
  JOIN application_types application_type
    ON application_type.id = application_record.application_type_id
  LEFT JOIN application_programme_choices programme_choice
    ON programme_choice.application_id = application_record.id
   AND programme_choice.deleted_at IS NULL
 WHERE application_record.deleted_at IS NULL
""");
    List<Object> arguments = new ArrayList<>();
    appendUuidFilter(sql, arguments, "application_record.intake_id", query.intakeId());
    appendUuidFilter(
        sql, arguments, "application_record.application_type_id", query.applicationTypeId());
    appendTextFilter(sql, arguments, "applicant.applicant_category_code", query.categoryCode());
    appendTextFilter(sql, arguments, "applicant.gender_code", query.genderCode());
    appendRegisterScope(sql, arguments, query);
    sql.append(
        """
         GROUP BY application_record.id, application_record.application_number,
                  application_record.submitted_at, application_record.status,
                  application_record.payment_required, application_record.payment_confirmed_at,
                  application_record.payment_override_by_user_id, application_record.intake_code,
                  application_record.intake_name, application_type.code, application_type.name,
                  applicant.applicant_number, applicant.first_name, applicant.middle_names,
                  applicant.last_name, applicant.primary_email, applicant.primary_phone,
                  applicant.applicant_category_code, applicant.gender_code,
                  application_record.calculated_total_points
         ORDER BY applicant.last_name, applicant.first_name, application_record.application_number, application_record.id
        """);
    String source = sql.toString();
    int count =
        jdbcTemplate.queryForObject(
            "select count(*) from (" + source + " limit 50001) report",
            Integer.class,
            arguments.toArray());
    return new java.util.AbstractList<>() {
      int page = -1;
      List<AdmissionsDetailedExportRow> loaded;

      public int size() {
        return count;
      }

      public AdmissionsDetailedExportRow get(int index) {
        java.util.Objects.checkIndex(index, count);
        if (index / 100 != page) {
          var params = new ArrayList<>(arguments);
          params.add(100 * (index / 100));
          loaded =
              jdbcTemplate.query(
                  DETAILED_PAGE.formatted(source),
                  AdmissionsPipelineReportRepository::mapDetailedExportRow,
                  params.toArray());
          page = index / 100;
        }
        return loaded.get(index % 100);
      }
    };
  }

  public AdmissionsPipelineFilterOptions findFilterOptions() {
    return new AdmissionsPipelineFilterOptions(
        jdbcTemplate.query(
            """
            SELECT DISTINCT intake_id::text AS value, intake_code AS code, intake_name AS label
              FROM applications WHERE deleted_at IS NULL
             ORDER BY intake_code, intake_name
            """,
            AdmissionsPipelineReportRepository::mapFilterOption),
        jdbcTemplate.query(
            """
            SELECT DISTINCT application_type.id::text AS value,
                   application_type.code, application_type.name AS label
              FROM application_types application_type
              JOIN applications application_record
                ON application_record.application_type_id = application_type.id
               AND application_record.deleted_at IS NULL
             ORDER BY application_type.code, application_type.name
            """,
            AdmissionsPipelineReportRepository::mapFilterOption),
        jdbcTemplate.query(
            """
            SELECT DISTINCT programme_id::text AS value,
                   COALESCE(programme_code, programme_id::text) AS code,
                   COALESCE(programme_name, programme_code, programme_id::text) AS label
              FROM application_programme_choices
             WHERE deleted_at IS NULL
             ORDER BY code, label
            """,
            AdmissionsPipelineReportRepository::mapFilterOption),
        jdbcTemplate.query(
            """
            SELECT DISTINCT applicant.applicant_category_code AS value,
                   applicant.applicant_category_code AS code,
                   INITCAP(REPLACE(applicant.applicant_category_code, '_', ' ')) AS label
              FROM applicants applicant
              JOIN applications application_record
                ON application_record.applicant_id = applicant.id
               AND application_record.deleted_at IS NULL
             ORDER BY code
            """,
            AdmissionsPipelineReportRepository::mapFilterOption),
        jdbcTemplate.query(
            """
            SELECT DISTINCT applicant.gender_code AS value,
                   applicant.gender_code AS code,
                   INITCAP(REPLACE(applicant.gender_code, '_', ' ')) AS label
              FROM applicants applicant
              JOIN applications application_record
                ON application_record.applicant_id = applicant.id
               AND application_record.deleted_at IS NULL
             WHERE applicant.gender_code IS NOT NULL
             ORDER BY code
            """,
            AdmissionsPipelineReportRepository::mapFilterOption));
  }

  // An application may have several ranked choices. Both predicates must match one choice.
  static void appendRegisterScope(
      StringBuilder sql, List<Object> args, AdmissionsPipelineReportQuery query) {
    if (query.applicationStatus() != null) {
      sql.append(" and application_record.status=?");
      args.add(query.applicationStatus().name());
    }
    if (query.academicUnit() == null && query.programmeId() == null) return;
    sql.append(
        " and exists (select 1 from application_programme_choices c where c.application_id=application_record.id and c.deleted_at is null");
    appendUuidFilter(sql, args, "c.programme_id", query.programmeId());
    appendUnit(sql, args, query.academicUnit());
    sql.append(")");
  }

  private static void appendUnit(
      StringBuilder sql, List<Object> args, AdmissionsPipelineReportQuery.AcademicUnitScope unit) {
    if (unit == null) return;
    sql.append(" and c.owning_academic_unit_id in (")
        .append(String.join(",", java.util.Collections.nCopies(unit.ids().size(), "?")))
        .append(")");
    args.addAll(unit.ids());
  }

  public record Option(String id, String code, String name, boolean hasChildren) {
    public Option(String id, String code, String name) {
      this(id, code, name, false);
    }
  }

  public record Options(List<Option> items, long totalElements) {}

  public Options options(String resource, Map<String, String> params) {
    return options(resource, params, null);
  }

  public Options options(
      String resource,
      Map<String, String> params,
      AdmissionsPipelineReportQuery.AcademicUnitScope unit) {
    var page =
        RegisterQuery.page(
            Integer.parseInt(params.getOrDefault("page", "0")),
            Integer.parseInt(params.getOrDefault("size", "25")));
    List<Object> args = new ArrayList<>();
    String columns =
        switch (resource) {
          case "intakes" -> "a.intake_id::text, a.intake_code, a.intake_name";
          case "applicationTypes" -> "t.id::text, t.code, t.name";
          case "programmes" ->
              "c.programme_id::text,"
                  + " coalesce(c.programme_code,c.programme_id::text),coalesce(c.programme_name,c.programme_code)";
          case "categories" ->
              "p.applicant_category_code, p.applicant_category_code,"
                  + " initcap(replace(p.applicant_category_code,'_',' '))";
          case "statuses" -> "a.status,a.status,initcap(replace(a.status,'_',' '))";
          case "genders" -> "p.gender_code, p.gender_code, initcap(replace(p.gender_code,'_',' '))";
          default -> throw new IllegalArgumentException("Unknown Admissions report filter.");
        };
    String joins =
        switch (resource) {
          case "programmes" ->
              " join application_programme_choices c on c.application_id=a.id and c.deleted_at is"
                  + " null";
          case "applicationTypes" -> " join application_types t on t.id=a.application_type_id";
          default -> " join applicants p on p.id=a.applicant_id";
        };
    StringBuilder sql =
        new StringBuilder(
            "with options(id,code,name) as (select "
                + columns
                + " from applications a"
                + joins
                + " where a.deleted_at is null");
    appendUnit(sql, args, unit);
    if (params.containsKey("intakeId"))
      appendUuidFilter(sql, args, "a.intake_id", UUID.fromString(params.get("intakeId")));
    sql.append(
        "), choices as (select distinct on (id) id,code,name from options where id is not null"
            + " order by id,code,name) ");
    StringBuilder scope = new StringBuilder(" from choices where true");
    if (params.containsKey("ids")) {
      var ids = params.get("ids").split(",");
      if (ids.length > 100) throw new IllegalArgumentException("Select at most 100 values.");
      scope.append(
          " and id in (" + String.join(",", java.util.Collections.nCopies(ids.length, "?")) + ")");
      args.addAll(List.of(ids));
    }
    if (!params.getOrDefault("search", "").isBlank()) {
      scope.append(" and lower(concat_ws(' ',code,name)) like ? escape '!'");
      args.add(RegisterQuery.pattern(params.get("search").trim(), false));
    }
    long total =
        jdbcTemplate.queryForObject(sql + "select count(*)" + scope, Long.class, args.toArray());
    args.add(page.getPageSize());
    args.add(page.getOffset());
    return new Options(
        jdbcTemplate.query(
            sql + "select id,code,name" + scope + " order by code,name,id limit ? offset ?",
            (rs, n) -> new Option(rs.getString(1), rs.getString(2), rs.getString(3)),
            args.toArray()),
        total);
  }

  // Keep the dashboard bounded regardless of the number of applications or ranked choices.
  public AdmissionsPipelineReport dashboard(
      AdmissionsPipelineReportQuery query, java.time.Instant now) {
    var sql = new StringBuilder("with records as (" + REPORT_SELECT);
    var args = new ArrayList<Object>();
    appendUuidFilter(sql, args, "application_record.intake_id", query.intakeId());
    appendUuidFilter(
        sql, args, "application_record.application_type_id", query.applicationTypeId());
    appendTextFilter(sql, args, "applicant.applicant_category_code", query.categoryCode());
    appendTextFilter(sql, args, "applicant.gender_code", query.genderCode());
    appendUuidFilter(sql, args, "programme_choice.programme_id", query.programmeId());
    sql.append(
        """
), summary as (
  select *,case when not payment_required then 'NOT_REQUIRED' when payment_confirmed_at is not null then 'PAID'
    when payment_override_by_user_id is not null then 'WAIVED' else 'PENDING' end payment
  from records
)
""");
    Object[] values = args.toArray();
    var counts =
        jdbcTemplate.queryForMap(
            sql
                + "select count(distinct application_id) applications,count(distinct choice_id)"
                + " filter(where choice_rank=1) applicants from summary",
            values);
    var ranks =
        jdbcTemplate.query(
            sql
                + "select choice_rank,count(choice_id),count(distinct application_id) from summary"
                + " where choice_id is not null group by choice_rank order by choice_rank",
            (rs, n) -> new RankedChoiceCount(rs.getInt(1), rs.getLong(2), rs.getLong(3)),
            values);
    var intakes =
        jdbcTemplate.query(
            sql
                + """
select intake_id,min(intake_code),min(intake_name),count(distinct application_id),count(distinct choice_id) filter(where choice_rank=1),
  count(distinct application_id) filter(where application_status='ACCEPTED'),
  count(distinct application_id) filter(where application_status='CONVERTED')
from summary group by intake_id order by 4 desc,2,intake_id limit 6
""",
            (rs, n) ->
                new IntakeStatistic(
                    rs.getObject(1, UUID.class),
                    rs.getString(2),
                    rs.getString(3),
                    rs.getLong(4),
                    rs.getLong(5),
                    List.of(
                        new DimensionCount("ACCEPTED", rs.getLong(6)),
                        new DimensionCount("CONVERTED", rs.getLong(7))),
                    List.of(),
                    List.of(),
                    List.of()),
            values);
    var programmes =
        jdbcTemplate.query(
            sql
                + """
select programme_id,min(programme_code),min(programme_name),min(owning_academic_unit_name),count(distinct application_id),count(distinct choice_id) filter(where choice_rank=1),count(choice_id),
  count(distinct application_id) filter(where application_status='ACCEPTED'),
  count(distinct application_id) filter(where application_status='CONVERTED')
from summary where programme_id is not null group by programme_id order by 7 desc,2,programme_id limit 6
""",
            (rs, n) ->
                new ProgrammeStatistic(
                    rs.getObject(1, UUID.class),
                    rs.getString(2),
                    rs.getString(3),
                    rs.getString(4),
                    rs.getLong(5),
                    rs.getLong(6),
                    rs.getLong(7),
                    List.of(
                        new DimensionCount("ACCEPTED", rs.getLong(8)),
                        new DimensionCount("CONVERTED", rs.getLong(9))),
                    List.of(),
                    List.of(),
                    List.of()),
            values);
    return new AdmissionsPipelineReport(
        now,
        ((Number) counts.get("applications")).longValue(),
        ((Number) counts.get("applicants")).longValue(),
        jdbcTemplate.query(
            sql
                + "select application_status,count(distinct application_id) from summary group by"
                + " application_status order by 1",
            (rs, n) -> new DimensionCount(rs.getString(1), rs.getLong(2)),
            values),
        jdbcTemplate.query(
            sql
                + "select payment,count(distinct application_id) from summary group by payment"
                + " order by 1",
            (rs, n) -> new DimensionCount(rs.getString(1), rs.getLong(2)),
            values),
        List.of(),
        List.of(),
        ranks,
        intakes,
        programmes,
        new AdmissionsPipelineFilterOptions(List.of(), List.of(), List.of(), List.of(), List.of()));
  }

  private static void appendUuidFilter(
      StringBuilder sql, List<Object> arguments, String column, UUID value) {
    if (value != null) {
      sql.append(" AND ").append(column).append(" = ?");
      arguments.add(value);
    }
  }

  private static void appendTextFilter(
      StringBuilder sql, List<Object> arguments, String column, String value) {
    if (value != null) {
      sql.append(" AND UPPER(").append(column).append(") = ?");
      arguments.add(value.toUpperCase(Locale.ROOT));
    }
  }

  private static AdmissionsPipelineReportRow mapReportRow(ResultSet resultSet, int rowNumber)
      throws SQLException {
    Timestamp paymentConfirmedAt = resultSet.getTimestamp("payment_confirmed_at");
    return new AdmissionsPipelineReportRow(
        resultSet.getObject("application_id", UUID.class),
        resultSet.getObject("applicant_id", UUID.class),
        resultSet.getString("application_status"),
        resultSet.getBoolean("payment_required"),
        paymentConfirmedAt == null ? null : paymentConfirmedAt.toInstant(),
        resultSet.getObject("payment_override_by_user_id", UUID.class),
        resultSet.getObject("intake_id", UUID.class),
        resultSet.getString("intake_code"),
        resultSet.getString("intake_name"),
        resultSet.getObject("application_type_id", UUID.class),
        resultSet.getString("application_type_code"),
        resultSet.getString("application_type_name"),
        resultSet.getString("applicant_category_code"),
        resultSet.getString("gender_code"),
        resultSet.getObject("choice_id", UUID.class),
        resultSet.getObject("choice_rank", Integer.class),
        resultSet.getObject("programme_id", UUID.class),
        resultSet.getString("programme_code"),
        resultSet.getString("programme_name"),
        resultSet.getString("owning_academic_unit_name"));
  }

  private static AdmissionsDetailedExportRow mapDetailedExportRow(
      ResultSet resultSet, int rowNumber) throws SQLException {
    Timestamp submittedAt = resultSet.getTimestamp("submitted_at");
    return new AdmissionsDetailedExportRow(
        resultSet.getObject("application_id", UUID.class),
        resultSet.getString("application_number"),
        submittedAt == null ? null : submittedAt.toInstant(),
        resultSet.getString("application_status"),
        resultSet.getString("payment_status"),
        resultSet.getString("intake_code"),
        resultSet.getString("intake_name"),
        resultSet.getString("application_type_code"),
        resultSet.getString("application_type_name"),
        resultSet.getString("applicant_number"),
        resultSet.getString("applicant_name"),
        resultSet.getString("primary_email"),
        resultSet.getString("primary_phone"),
        resultSet.getString("applicant_category_code"),
        resultSet.getString("gender_code"),
        resultSet.getBigDecimal("calculated_total_points"),
        resultSet.getString("programme_choices"),
        resultSet.getString("o_level"),
        resultSet.getString("a_level"),
        resultSet.getString("other_awards"));
  }

  private static FilterOption mapFilterOption(ResultSet resultSet, int rowNumber)
      throws SQLException {
    return new FilterOption(
        resultSet.getString("value"), resultSet.getString("code"), resultSet.getString("label"));
  }
}
