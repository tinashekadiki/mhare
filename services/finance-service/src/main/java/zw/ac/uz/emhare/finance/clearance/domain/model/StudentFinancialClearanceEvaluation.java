package zw.ac.uz.emhare.finance.clearance.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.envers.Audited;
import zw.ac.uz.emhare.common.messaging.StudentFinancialClearanceRequestedEvent;
import zw.ac.uz.emhare.common.persistence.AuditableEntity;
import zw.ac.uz.emhare.finance.student.domain.model.StudentFinanceAccount;

/** Durable result of evaluating one registration-clearance request. @author Tinashe K */
@Audited
@Entity
@Table(name = "student_financial_clearance_evaluations")
@SQLRestriction("deleted_at IS NULL")
public class StudentFinancialClearanceEvaluation extends AuditableEntity {
  @Column(name = "request_event_id", nullable = false, unique = true)
  private UUID requestEventId;

  @Column(name = "registration_session_id", nullable = false)
  private UUID registrationSessionId;

  @Column(name = "student_id", nullable = false)
  private UUID studentId;

  @Column(name = "programme_enrolment_id", nullable = false)
  private UUID programmeEnrolmentId;

  @Column(name = "academic_period_id", nullable = false)
  private UUID academicPeriodId;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "student_finance_account_id", nullable = false)
  private StudentFinanceAccount studentFinanceAccount;

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "policy_id")
  private StudentFinancialClearancePolicy policy;

  @Column(name = "base_currency_code", nullable = false, length = 3)
  private String baseCurrencyCode;

  @Column(name = "outstanding_base_amount", nullable = false, precision = 19, scale = 2)
  private BigDecimal outstandingBaseAmount;

  @Column(nullable = false)
  private boolean cleared;

  @Column(name = "clearance_code", nullable = false, length = 80)
  private String clearanceCode;

  @Column(nullable = false, length = 1000)
  private String reason;

  @Column(name = "evaluated_at", nullable = false)
  private Instant evaluatedAt;

  protected StudentFinancialClearanceEvaluation() {}

  public StudentFinancialClearanceEvaluation(
      StudentFinancialClearanceRequestedEvent request,
      StudentFinanceAccount account,
      StudentFinancialClearancePolicy policy,
      BigDecimal balance,
      boolean cleared,
      String clearanceCode,
      String reason,
      Instant evaluatedAt) {
    this.requestEventId = request.eventId();
    this.registrationSessionId = request.registrationSessionId();
    this.studentId = request.studentId();
    this.programmeEnrolmentId = request.programmeEnrolmentId();
    this.academicPeriodId = request.academicPeriodId();
    this.studentFinanceAccount = java.util.Objects.requireNonNull(account);
    this.policy = policy;
    this.baseCurrencyCode = "USD";
    this.outstandingBaseAmount = java.util.Objects.requireNonNull(balance);
    this.cleared = cleared;
    this.clearanceCode = requireText(clearanceCode, "Clearance code");
    this.reason = requireText(reason, "Clearance reason");
    this.evaluatedAt = java.util.Objects.requireNonNull(evaluatedAt);
  }

  private static String requireText(String value, String label) {
    if (value == null || value.isBlank())
      throw new IllegalArgumentException(label + " is required.");
    return value.trim();
  }

  public UUID getRequestEventId() {
    return requestEventId;
  }

  public UUID getRegistrationSessionId() {
    return registrationSessionId;
  }

  public UUID getStudentId() {
    return studentId;
  }

  public UUID getProgrammeEnrolmentId() {
    return programmeEnrolmentId;
  }

  public UUID getAcademicPeriodId() {
    return academicPeriodId;
  }

  public StudentFinanceAccount getStudentFinanceAccount() {
    return studentFinanceAccount;
  }

  public StudentFinancialClearancePolicy getPolicy() {
    return policy;
  }

  public String getBaseCurrencyCode() {
    return baseCurrencyCode;
  }

  public BigDecimal getOutstandingBaseAmount() {
    return outstandingBaseAmount;
  }

  public boolean isCleared() {
    return cleared;
  }

  public String getClearanceCode() {
    return clearanceCode;
  }

  public String getReason() {
    return reason;
  }

  public Instant getEvaluatedAt() {
    return evaluatedAt;
  }
}
