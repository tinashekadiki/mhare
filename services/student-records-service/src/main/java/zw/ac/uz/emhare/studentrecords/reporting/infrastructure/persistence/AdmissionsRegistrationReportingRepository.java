package zw.ac.uz.emhare.studentrecords.reporting.infrastructure.persistence;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import zw.ac.uz.emhare.studentrecords.reporting.AdmissionsRegistrationOutcome;

/**
 * Read-only Student Records projection for cross-service admissions reporting. @author Tinashe K
 */
@Repository
public class AdmissionsRegistrationReportingRepository {

  private final JdbcTemplate jdbcTemplate;

  public AdmissionsRegistrationReportingRepository(JdbcTemplate jdbcTemplate) {
    this.jdbcTemplate = jdbcTemplate;
  }

  public zw.ac.uz.emhare.common.admissions.AdmissionCorrectionEvidence.Verification
      verifyCorrection(zw.ac.uz.emhare.common.admissions.AdmissionCorrectionEvidence evidence)
          throws IllegalStateException, IllegalArgumentException {
    var conversion =
        jdbcTemplate.query(
            """
SELECT student_id,programme_enrolment_id FROM student_conversion_requests
WHERE source_application_id=? AND source_offer_id=? AND status='COMPLETED' AND deleted_at IS NULL
""",
            (rs, n) ->
                new java.util.UUID[] {
                  rs.getObject(1, java.util.UUID.class), rs.getObject(2, java.util.UUID.class)
                },
            evidence.applicationId(),
            evidence.offerId());
    if (conversion.size() != 1)
      throw new IllegalStateException("The original Registry conversion is still unresolved.");
    var student = conversion.getFirst()[0];
    var enrolment = conversion.getFirst()[1];
    if (evidence.studentId() != null && !student.equals(evidence.studentId()))
      throw new IllegalStateException("The converted student differs from the admissions record.");
    if (!"NO_CHANGE".equals(evidence.action())) {
      String query =
          switch (evidence.action()) {
            case "PROGRAMME_TRANSFER" ->
                "SELECT EXISTS(SELECT 1 FROM programme_transfer_requests WHERE id=? AND"
                    + " source_enrolment_id=? AND status='APPLIED' AND applied_at>=? AND deleted_at"
                    + " IS NULL)";
            case "REGISTRATION_AMENDMENT" ->
                "SELECT EXISTS(SELECT 1 FROM registration_amendments a JOIN registration_sessions s"
                    + " ON s.id=a.registration_session_id WHERE a.id=? AND"
                    + " s.programme_enrolment_id=? AND a.status='APPLIED' AND a.applied_at>=? AND"
                    + " a.deleted_at IS NULL AND s.deleted_at IS NULL)";
            case "LIFECYCLE_CHANGE" ->
                "SELECT EXISTS(SELECT 1 FROM student_lifecycle_change_requests l JOIN"
                    + " student_programme_enrolments e ON e.student_id=l.student_id WHERE l.id=?"
                    + " AND e.id=? AND l.request_type='STATUS_CHANGE' AND"
                    + " l.request_status='APPLIED' AND l.applied_at>=? AND l.deleted_at IS NULL AND"
                    + " e.deleted_at IS NULL)";
            default -> throw new IllegalArgumentException("Choose a Registry outcome.");
          };
      if (!Boolean.TRUE.equals(
          jdbcTemplate.queryForObject(
              query,
              Boolean.class,
              evidence.recordId(),
              enrolment,
              java.sql.Timestamp.from(evidence.reviewStartedAt()))))
        throw new IllegalStateException(
            "No applied Registry decision matches this case, record and review period.");
    }
    return evidence.verified(student);
  }

  public boolean governsApplication(java.util.UUID applicationId) {
    return Boolean.TRUE.equals(
        jdbcTemplate.queryForObject(
            """
SELECT EXISTS (
    SELECT 1 FROM student_conversion_requests WHERE source_application_id=? AND deleted_at IS NULL
    UNION ALL SELECT 1 FROM students WHERE source_application_id=? AND deleted_at IS NULL
    UNION ALL SELECT 1 FROM returning_student_reviews WHERE accepted_offer->>'applicationId'=? AND deleted_at IS NULL
)
""",
            Boolean.class,
            applicationId,
            applicationId,
            applicationId.toString()));
  }

  public List<AdmissionsRegistrationOutcome> findOutcomes(List<java.util.UUID> ids) {
    if (ids.isEmpty() || ids.size() > 100)
      throw new IllegalArgumentException("Provide 1 to 100 application IDs.");
    return jdbcTemplate.query(
        """
SELECT DISTINCT ON (COALESCE(conversion.source_application_id,student.source_application_id)) COALESCE(conversion.source_application_id, student.source_application_id) AS source_application_id,
       enrolment.source_offer_id,
       student.id AS student_id,
       student.student_number,
       enrolment.programme_id,
       enrolment.programme_code,
       enrolment.programme_name,
       enrolment.intake_id,
       registration.status AS registration_status,
       registration.confirmed_at AS registration_confirmed_at
  FROM students student
  JOIN student_programme_enrolments enrolment
    ON enrolment.student_id = student.id
   AND enrolment.deleted_at IS NULL
  LEFT JOIN student_conversion_requests conversion
    ON conversion.programme_enrolment_id = enrolment.id
   AND conversion.source_offer_id = enrolment.source_offer_id
   AND conversion.deleted_at IS NULL
  LEFT JOIN LATERAL (
       SELECT session.status, session.confirmed_at
         FROM registration_sessions session
        WHERE session.student_id = student.id
          AND session.programme_enrolment_id = enrolment.id
          AND session.deleted_at IS NULL
        ORDER BY session.initiated_at DESC
        LIMIT 1
  ) registration ON TRUE
 WHERE student.deleted_at IS NULL
 AND COALESCE(conversion.source_application_id,student.source_application_id) IN (%s)
 ORDER BY COALESCE(conversion.source_application_id,student.source_application_id), (registration.status='CONFIRMED') DESC NULLS LAST, enrolment.id
"""
            .formatted(String.join(",", java.util.Collections.nCopies(ids.size(), "?"))),
        AdmissionsRegistrationReportingRepository::mapOutcome,
        ids.toArray());
  }

  private static AdmissionsRegistrationOutcome mapOutcome(ResultSet resultSet, int rowNumber)
      throws SQLException {
    Timestamp confirmedAt = resultSet.getTimestamp("registration_confirmed_at");
    return new AdmissionsRegistrationOutcome(
        resultSet.getObject("source_application_id", java.util.UUID.class),
        resultSet.getObject("source_offer_id", java.util.UUID.class),
        resultSet.getObject("student_id", java.util.UUID.class),
        resultSet.getString("student_number"),
        resultSet.getObject("programme_id", java.util.UUID.class),
        resultSet.getString("programme_code"),
        resultSet.getString("programme_name"),
        resultSet.getObject("intake_id", java.util.UUID.class),
        resultSet.getString("registration_status"),
        confirmedAt == null ? null : confirmedAt.toInstant());
  }
}
