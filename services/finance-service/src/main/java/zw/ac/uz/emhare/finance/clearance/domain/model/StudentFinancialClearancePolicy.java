package zw.ac.uz.emhare.finance.clearance.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.envers.Audited;
import zw.ac.uz.emhare.common.persistence.MakerCheckerEntity;

/** Finance-owned registration-clearance threshold. @author Tinashe K */
@Audited
@Entity
@Table(name = "student_financial_clearance_policies")
@SQLRestriction("deleted_at IS NULL")
public class StudentFinancialClearancePolicy extends MakerCheckerEntity {
  public enum Status {
    DRAFT,
    ACTIVE,
    RETIRED
  }

  @Column(nullable = false, unique = true, length = 50)
  private String code;

  @Column(nullable = false, length = 180)
  private String name;

  @Column(name = "academic_period_id")
  private UUID academicPeriodId;

  @Column(name = "maximum_outstanding_base_amount", nullable = false, precision = 19, scale = 2)
  private BigDecimal maximumOutstandingBaseAmount;

  @Column(name = "valid_from", nullable = false)
  private Instant validFrom;

  @Column(name = "valid_until")
  private Instant validUntil;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 20)
  private Status status;

  @Column(name = "requested_by_user_id", nullable = false)
  private UUID requestedByUserId;

  @Column(name = "requested_at", nullable = false)
  private Instant requestedAt;

  @Column(name = "approved_by_user_id")
  private UUID approvedByUserId;

  @Column(name = "approved_at")
  private Instant approvedAt;

  @Column(name = "approval_reason", length = 1000)
  private String approvalReason;

  @Column(name = "retired_by_user_id")
  private UUID retiredByUserId;

  @Column(name = "retired_at")
  private Instant retiredAt;

  @Column(name = "retirement_reason", length = 1000)
  private String retirementReason;

  protected StudentFinancialClearancePolicy() {}

  public StudentFinancialClearancePolicy(
      String code,
      String name,
      UUID academicPeriodId,
      BigDecimal maximumOutstandingBaseAmount,
      Instant validFrom,
      Instant validUntil,
      UUID requester,
      Instant requestedAt) {
    Instant validatedFrom = java.util.Objects.requireNonNull(validFrom);
    if (maximumOutstandingBaseAmount == null || maximumOutstandingBaseAmount.signum() < 0) {
      throw new IllegalArgumentException("Maximum outstanding USD amount cannot be negative.");
    }
    if (validUntil != null && !validUntil.isAfter(validatedFrom)) {
      throw new IllegalArgumentException("Clearance-policy end must be after its start.");
    }
    this.code = requireText(code, "Policy code").toUpperCase(Locale.ROOT);
    this.name = requireText(name, "Policy name");
    this.academicPeriodId = academicPeriodId;
    this.maximumOutstandingBaseAmount = maximumOutstandingBaseAmount;
    this.validFrom = validatedFrom;
    this.validUntil = validUntil;
    this.status = Status.DRAFT;
    this.requestedByUserId = java.util.Objects.requireNonNull(requester);
    this.requestedAt = java.util.Objects.requireNonNull(requestedAt);
  }

  public void activate(UUID approver, String reason, Instant at) {
    if (status != Status.DRAFT)
      throw new IllegalStateException("Only a draft policy can be activated.");
    if (!recordDecisionIfAllowed("approval", approver, requestedByUserId)) {
      throw new IllegalStateException("Another Finance officer must activate the policy.");
    }
    String validatedReason = requireText(reason, "Approval reason");
    java.util.Objects.requireNonNull(at);
    status = Status.ACTIVE;
    approvedByUserId = approver;
    approvedAt = at;
    approvalReason = validatedReason;
  }

  public void retire(UUID actor, String reason, Instant at) {
    if (status != Status.ACTIVE)
      throw new IllegalStateException("Only an active policy can be retired.");
    UUID validatedActor = java.util.Objects.requireNonNull(actor);
    Instant validatedAt = java.util.Objects.requireNonNull(at);
    String validatedReason = requireText(reason, "Retirement reason");
    status = Status.RETIRED;
    retiredByUserId = validatedActor;
    retiredAt = validatedAt;
    retirementReason = validatedReason;
  }

  public boolean effectiveFor(UUID periodId, Instant at) {
    return status == Status.ACTIVE
        && (academicPeriodId == null || academicPeriodId.equals(periodId))
        && !at.isBefore(validFrom)
        && (validUntil == null || at.isBefore(validUntil));
  }

  private static String requireText(String value, String label) {
    if (value == null || value.isBlank())
      throw new IllegalArgumentException(label + " is required.");
    return value.trim();
  }

  public String getCode() {
    return code;
  }

  public String getName() {
    return name;
  }

  public UUID getAcademicPeriodId() {
    return academicPeriodId;
  }

  public BigDecimal getMaximumOutstandingBaseAmount() {
    return maximumOutstandingBaseAmount;
  }

  public Instant getValidFrom() {
    return validFrom;
  }

  public Instant getValidUntil() {
    return validUntil;
  }

  public Status getStatus() {
    return status;
  }

  public UUID getRequestedByUserId() {
    return requestedByUserId;
  }

  public Instant getRequestedAt() {
    return requestedAt;
  }

  public UUID getApprovedByUserId() {
    return approvedByUserId;
  }

  public Instant getApprovedAt() {
    return approvedAt;
  }

  public String getApprovalReason() {
    return approvalReason;
  }

  public UUID getRetiredByUserId() {
    return retiredByUserId;
  }

  public Instant getRetiredAt() {
    return retiredAt;
  }

  public String getRetirementReason() {
    return retirementReason;
  }
}
