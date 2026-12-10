package zw.ac.uz.emhare.finance.collections.infrastructure.persistence;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import zw.ac.uz.emhare.common.admissions.AdmissionCorrectionEvidence;

/**
 * Checks the permanent student's Finance account and previously posted evidence. @author Tinashe K
 */
@Repository
public class AdmissionCorrectionFinanceEvidenceRepository {
  private final JdbcTemplate database;

  public AdmissionCorrectionFinanceEvidenceRepository(JdbcTemplate database) {
    this.database = database;
  }

  public AdmissionCorrectionEvidence.Verification verify(AdmissionCorrectionEvidence evidence)
      throws IllegalStateException, IllegalArgumentException {
    var student =
        java.util.Objects.requireNonNull(
            evidence.studentId(), "Registry must first confirm the student.");
    var accounts =
        database.query(
            "SELECT id FROM student_finance_accounts WHERE student_id=? AND deleted_at IS NULL",
            (rs, row) -> rs.getObject(1, java.util.UUID.class),
            student);
    if (accounts.size() != 1)
      throw new IllegalStateException(
          "The Registry student does not have a single provisioned Finance account.");
    if (!"NO_CHANGE".equals(evidence.action())) {
      String statement =
          switch (evidence.action()) {
            case "CREDIT_NOTE" ->
                "SELECT EXISTS(SELECT 1 FROM finance_credit_notes n JOIN finance_invoices i ON i.id=n.invoice_id WHERE n.id=? AND i.student_finance_account_id=? AND n.status='POSTED' AND n.posted_at>=? AND n.deleted_at IS NULL AND i.deleted_at IS NULL)";
            case "PAYMENT_REVERSAL" ->
                "SELECT EXISTS(SELECT 1 FROM student_payment_reversals r JOIN student_account_payments p ON p.id=r.payment_id LEFT JOIN student_payment_suspense_resolutions s ON s.payment_id=p.id AND s.deleted_at IS NULL WHERE r.id=? AND COALESCE(p.student_finance_account_id,s.student_finance_account_id)=? AND r.reversed_at>=? AND r.deleted_at IS NULL AND p.deleted_at IS NULL)";
            default -> throw new IllegalArgumentException("Choose a Finance outcome.");
          };
      if (!Boolean.TRUE.equals(
          database.queryForObject(
              statement,
              Boolean.class,
              evidence.recordId(),
              accounts.getFirst(),
              java.sql.Timestamp.from(evidence.reviewStartedAt()))))
        throw new IllegalStateException(
            "Finance could not match this posted record to the student and review period.");
    }
    return evidence.verified(student);
  }
}
