package zw.ac.uz.emhare.studentrecords.reporting.registration.infrastructure.persistence;

import java.sql.Types;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import zw.ac.uz.emhare.common.persistence.RegisterQuery;
import zw.ac.uz.emhare.studentrecords.reporting.registration.domain.model.RegistrationReportType;

/** Read-only, service-owned operational registration registers. @author Tinashe K */
@Repository
public class RegistrationOperationalReportRepository {
  private final JdbcTemplate jdbc;

  public RegistrationOperationalReportRepository(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  public ReportPage query(RegistrationReportType type, ReportScope scope, int page, int size) {
    return query(type, scope, page, size, Map.of());
  }

  public ReportPage query(
      RegistrationReportType type,
      ReportScope scope,
      int page,
      int size,
      Map<String, String> parameters) {
    QueryDefinition definition = definition(type);
    var register = RegisterQuery.sql(definition.columns(), parameters);
    // Alias only visible report columns. The remaining scope and audit columns keep their names.
    String aliases =
        IntStream.range(0, definition.columns().size())
            .mapToObj(index -> "c" + index)
            .collect(Collectors.joining(","));
    String filteredSql =
        "SELECT * FROM ("
            + definition.sql()
            + ") source("
            + aliases
            + ")"
            + filters(type)
            + register.where();
    Object[] scopeArguments = arguments(scope);
    Object[] arguments =
        Arrays.copyOf(scopeArguments, scopeArguments.length + register.values().size());
    System.arraycopy(
        register.values().toArray(), 0, arguments, scopeArguments.length, register.values().size());
    int[] argumentTypes = Arrays.copyOf(argumentTypes(), arguments.length);
    Arrays.fill(argumentTypes, scopeArguments.length, arguments.length, Types.VARCHAR);
    long total =
        jdbc.queryForObject(
            "SELECT count(*) FROM (" + filteredSql + ") report_rows",
            arguments,
            argumentTypes,
            Long.class);
    Object[] pageArguments = java.util.Arrays.copyOf(arguments, arguments.length + 2);
    pageArguments[arguments.length] = size;
    pageArguments[arguments.length + 1] = page * size;
    int[] pageArgumentTypes = java.util.Arrays.copyOf(argumentTypes, argumentTypes.length + 2);
    pageArgumentTypes[argumentTypes.length] = Types.INTEGER;
    pageArgumentTypes[argumentTypes.length + 1] = Types.INTEGER;
    List<Map<String, String>> rows =
        jdbc.query(
            filteredSql + register.order() + " LIMIT ? OFFSET ?",
            pageArguments,
            pageArgumentTypes,
            (resultSet, rowNumber) -> {
              Map<String, String> row = new LinkedHashMap<>();
              for (int index = 0; index < definition.columns().size(); index++) {
                Object value = resultSet.getObject(index + 1);
                row.put(
                    definition.columns().get(index), value == null ? "" : String.valueOf(value));
              }
              return row;
            });
    return new ReportPage(definition.columns(), rows, total, page, size);
  }

  private String filters(RegistrationReportType type) {
    String base =
        " WHERE deleted_at IS NULL"
            + " AND (CAST(? AS uuid) IS NULL OR academic_period_id = CAST(? AS uuid))"
            + " AND (CAST(? AS uuid) IS NULL OR programme_id = CAST(? AS uuid))"
            + " AND (CAST(? AS uuid) IS NULL OR academic_unit_id = CAST(? AS uuid))";
    if (type == RegistrationReportType.CLASS_LIST) {
      return base + " AND (CAST(? AS uuid) IS NULL OR module_id = CAST(? AS uuid))";
    }
    return base + " AND (CAST(? AS uuid) IS NULL OR CAST(? AS uuid) IS NOT NULL)";
  }

  private Object[] arguments(ReportScope scope) {
    return new Object[] {
      scope.academicPeriodId(), scope.academicPeriodId(),
      scope.programmeId(), scope.programmeId(),
      scope.academicUnitId(), scope.academicUnitId(),
      scope.moduleId(), scope.moduleId()
    };
  }

  private int[] argumentTypes() {
    return new int[] {
      Types.OTHER, Types.OTHER, Types.OTHER, Types.OTHER,
      Types.OTHER, Types.OTHER, Types.OTHER, Types.OTHER
    };
  }

  private QueryDefinition definition(RegistrationReportType type) {
    return switch (type) {
      case ENROLMENT ->
          new QueryDefinition(
              """
              SELECT s.student_number, concat_ws(' ', s.first_name, s.middle_names, s.last_name),
                     e.programme_code, e.programme_name, e.status, s.gender_code,
                     s.student_type_code, e.commencement_date, e.programme_id,
                     recent_registration.academic_period_id,
                     recent_registration.owning_academic_unit_id AS academic_unit_id,
                     e.deleted_at, e.id AS report_id
              FROM student_programme_enrolments e JOIN students s ON s.id=e.student_id
              LEFT JOIN LATERAL (
                SELECT rs.academic_period_id, rs.owning_academic_unit_id
                FROM registration_sessions rs
                WHERE rs.programme_enrolment_id=e.id AND rs.deleted_at IS NULL
                ORDER BY rs.initiated_at DESC, rs.id DESC LIMIT 1
              ) recent_registration ON true
              """,
              List.of(
                  "Student number",
                  "Student name",
                  "Programme code",
                  "Programme name",
                  "Enrolment status",
                  "Gender",
                  "Student type",
                  "Commencement date"));
      case CLASS_LIST ->
          new QueryDefinition(
              """
SELECT rm.module_code, rm.module_name, s.student_number,
       concat_ws(' ', s.first_name, s.middle_names, s.last_name),
       rs.programme_period_number, e.programme_code, rs.academic_period_code,
       s.photo_document_id, rs.academic_period_id, e.programme_id,
       rs.owning_academic_unit_id AS academic_unit_id, rm.module_id, rm.deleted_at, rm.id AS report_id
FROM registration_modules rm
JOIN registration_sessions rs ON rs.id=rm.registration_session_id AND rs.status='CONFIRMED'
JOIN students s ON s.id=rs.student_id
JOIN student_programme_enrolments e ON e.id=rs.programme_enrolment_id
""",
              List.of(
                  "Module code",
                  "Module name",
                  "Student number",
                  "Student name",
                  "Stage",
                  "Programme code",
                  "Academic period",
                  "Photo document ID"));
      case REGISTRATION_PROGRESS -> registrationDefinition(false);
      case LATE_REGISTRATIONS -> registrationDefinition(true);
      case LIFECYCLE_CHANGES ->
          new QueryDefinition(
              """
              SELECT s.student_number, concat_ws(' ', s.first_name, s.middle_names, s.last_name),
                     se.from_status, se.to_status, se.reason, se.effective_from,
                     se.effective_until, se.changed_at, e.programme_id,
                     recent_registration.academic_period_id,
                     recent_registration.owning_academic_unit_id AS academic_unit_id,
                     se.deleted_at, se.id AS report_id
              FROM student_status_events se
              JOIN students s ON s.id=se.student_id
              LEFT JOIN student_programme_enrolments e ON e.student_id=s.id AND e.status='ACTIVE'
              LEFT JOIN LATERAL (
                SELECT rs.academic_period_id, rs.owning_academic_unit_id
                FROM registration_sessions rs
                WHERE rs.programme_enrolment_id=e.id AND rs.deleted_at IS NULL
                ORDER BY rs.initiated_at DESC, rs.id DESC LIMIT 1
              ) recent_registration ON true
              """,
              List.of(
                  "Student number",
                  "Student name",
                  "From status",
                  "To status",
                  "Reason",
                  "Effective from",
                  "Effective until",
                  "Changed at"));
      case AMENDMENTS ->
          new QueryDefinition(
              """
SELECT rs.registration_number, ra.amendment_number, ra.status, ra.reason,
       ra.approval_required, ra.requested_at, ra.decided_at, ra.applied_at,
       rs.academic_period_id, e.programme_id,
       rs.owning_academic_unit_id AS academic_unit_id, ra.deleted_at, ra.id AS report_id
FROM registration_amendments ra
JOIN registration_sessions rs ON rs.id=ra.registration_session_id
JOIN student_programme_enrolments e ON e.id=rs.programme_enrolment_id
""",
              List.of(
                  "Registration number",
                  "Amendment",
                  "Status",
                  "Reason",
                  "Approval required",
                  "Requested at",
                  "Decided at",
                  "Applied at"));
      case CAPACITY_EXCEPTIONS ->
          new QueryDefinition(
              """
SELECT rs.registration_number, rm.module_code, mcp.capacity_limit, mca.status,
       ro.rule_code, ro.request_reason, mca.reserved_at, mca.confirmed_at,
       rs.academic_period_id, e.programme_id,
       rs.owning_academic_unit_id AS academic_unit_id, mca.deleted_at, mca.id AS report_id
FROM module_capacity_allocations mca
JOIN module_capacity_projections mcp ON mcp.id=mca.capacity_projection_id
JOIN registration_sessions rs ON rs.id=mca.registration_session_id
JOIN student_programme_enrolments e ON e.id=rs.programme_enrolment_id
LEFT JOIN registration_modules rm ON rm.id=mca.registration_module_id
JOIN registration_overrides ro ON ro.id=mca.registration_override_id
""",
              List.of(
                  "Registration number",
                  "Module code",
                  "Capacity",
                  "Allocation status",
                  "Override rule",
                  "Override reason",
                  "Reserved at",
                  "Confirmed at"));
      case OVERRIDE_USAGE ->
          new QueryDefinition(
              """
SELECT s.student_number, ro.rule_code, ro.scope_type, ro.status,
       ro.maximum_uses, ro.consumed_uses, ro.request_reason,
       ro.valid_from, ro.valid_until, ro.last_consumed_at,
       ro.academic_period_id, e.programme_id,
       rs.owning_academic_unit_id AS academic_unit_id, ro.deleted_at, ro.id AS report_id
FROM registration_overrides ro
JOIN students s ON s.id=ro.student_id
JOIN student_programme_enrolments e ON e.id=ro.programme_enrolment_id
LEFT JOIN registration_sessions rs ON rs.programme_enrolment_id=e.id
  AND rs.academic_period_id=ro.academic_period_id AND rs.deleted_at IS NULL
""",
              List.of(
                  "Student number",
                  "Rule",
                  "Scope",
                  "Status",
                  "Maximum uses",
                  "Consumed uses",
                  "Reason",
                  "Valid from",
                  "Valid until",
                  "Last consumed at"));
    };
  }

  private QueryDefinition registrationDefinition(boolean lateOnly) {
    return new QueryDefinition(
        """
        SELECT rs.registration_number,
               concat_ws(' ', s.first_name, s.middle_names, s.last_name),
               e.programme_code, rs.programme_period_number, rs.academic_period_code,
               rs.status, rs.registration_type, rs.late_registration,
               rs.initiated_at, rs.confirmed_at, rs.academic_period_id, e.programme_id,
               rs.owning_academic_unit_id AS academic_unit_id, rs.deleted_at, rs.id AS report_id
        FROM registration_sessions rs
        JOIN students s ON s.id=rs.student_id
        JOIN student_programme_enrolments e ON e.id=rs.programme_enrolment_id
        """
            + (lateOnly ? " WHERE rs.late_registration=true" : ""),
        List.of(
            "Registration number",
            "Student name",
            "Programme code",
            "Stage",
            "Academic period",
            "Status",
            "Registration type",
            "Late",
            "Initiated at",
            "Confirmed at"));
  }

  @com.fasterxml.jackson.annotation.JsonIgnoreProperties(ignoreUnknown = true)
  public record ReportScope(
      UUID academicPeriodId, UUID programmeId, UUID academicUnitId, UUID moduleId) {}

  public record ReportPage(
      List<String> columns,
      List<Map<String, String>> rows,
      long totalElements,
      int page,
      int size) {}

  private record QueryDefinition(String sql, List<String> columns) {}
}
