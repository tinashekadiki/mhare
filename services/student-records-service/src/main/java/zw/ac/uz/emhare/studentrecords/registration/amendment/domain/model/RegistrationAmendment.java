package zw.ac.uz.emhare.studentrecords.registration.amendment.domain.model;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.envers.Audited;
import org.hibernate.type.SqlTypes;
import zw.ac.uz.emhare.common.persistence.MakerCheckerEntity;
import zw.ac.uz.emhare.studentrecords.registration.domain.model.RegistrationSession;
import zw.ac.uz.emhare.studentrecords.registration.governance.domain.model.RegistrationOverride;
import zw.ac.uz.emhare.studentrecords.registration.governance.domain.model.RegistrationWindow;

/**
 * @author Tinashe K
 */
@Audited
@Entity
@Table(name = "registration_amendments")
@SQLRestriction("deleted_at IS NULL")
public class RegistrationAmendment extends MakerCheckerEntity {
  public enum Status {
    REQUESTED,
    APPROVED,
    REJECTED,
    APPLIED,
    FAILED
  }

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "registration_session_id")
  private RegistrationSession registrationSession;

  @Column(name = "amendment_number", nullable = false)
  private int amendmentNumber;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 20)
  private Status status;

  @Column(nullable = false, length = 1000)
  private String reason;

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "before_modules_json", nullable = false, columnDefinition = "jsonb")
  private String beforeModulesJson;

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "proposed_modules_json", nullable = false, columnDefinition = "jsonb")
  private String proposedModulesJson;

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "eligibility_evidence_json", nullable = false, columnDefinition = "jsonb")
  private String eligibilityEvidenceJson = "{}";

  @Column(name = "eligibility_checked_at")
  private Instant eligibilityCheckedAt;

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "registration_window_id")
  private RegistrationWindow registrationWindow;

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "registration_override_id")
  private RegistrationOverride registrationOverride;

  @Column(name = "approval_required", nullable = false)
  private boolean approvalRequired;

  @Column(name = "requested_by_user_id", nullable = false)
  private UUID requestedByUserId;

  @Column(name = "requested_at", nullable = false)
  private Instant requestedAt;

  @Column(name = "decided_by_user_id")
  private UUID decidedByUserId;

  @Column(name = "decided_at")
  private Instant decidedAt;

  @Column(name = "decision_reason", length = 1000)
  private String decisionReason;

  @Column(name = "applied_by_user_id")
  private UUID appliedByUserId;

  @Column(name = "applied_at")
  private Instant appliedAt;

  @Column(name = "failure_reason", length = 1000)
  private String failureReason;

  protected RegistrationAmendment() {}

  public RegistrationAmendment(
      RegistrationSession registrationSession,
      int amendmentNumber,
      String reason,
      String beforeModulesJson,
      String proposedModulesJson,
      RegistrationWindow window,
      RegistrationOverride override,
      boolean approvalRequired,
      UUID requester,
      Instant requestedAt) {
    if (registrationSession == null
        || registrationSession.getStatus()
            != zw.ac.uz.emhare.studentrecords.registration.domain.model.RegistrationStatus
                .CONFIRMED)
      throw new IllegalStateException("Only a confirmed registration can be amended.");
    if (amendmentNumber < 1)
      throw new IllegalArgumentException("Amendment number must be positive.");
    this.registrationSession = registrationSession;
    this.amendmentNumber = amendmentNumber;
    this.reason = requireReason(reason);
    this.beforeModulesJson = requireJson(beforeModulesJson, "Before Modules");
    this.proposedModulesJson = requireJson(proposedModulesJson, "Proposed Modules");
    this.registrationWindow = window;
    this.registrationOverride = override;
    this.approvalRequired = approvalRequired;
    this.requestedByUserId = requester;
    this.requestedAt = requestedAt;
    this.status = Status.REQUESTED;
  }

  public void applyAutomatically(UUID actor, Instant now) {
    if (approvalRequired)
      throw new IllegalStateException("This amendment requires independent approval.");
    requireRequested();
    status = Status.APPLIED;
    appliedByUserId = actor;
    appliedAt = now;
  }

  public void recordEligibilityEvidence(String evidenceJson, Instant checkedAt) {
    this.eligibilityEvidenceJson = requireJson(evidenceJson, "Eligibility evidence");
    this.eligibilityCheckedAt = java.util.Objects.requireNonNull(checkedAt);
  }

  public void decide(boolean approve, UUID actor, String reason, Instant now) {
    requireRequested();
    if (!recordDecisionIfAllowed("decision", actor, requestedByUserId))
      throw new IllegalStateException("The amendment requester cannot decide the same amendment.");
    decidedByUserId = actor;
    decidedAt = now;
    decisionReason = requireText(reason, "Decision reason");
    if (approve) {
      status = Status.APPLIED;
      appliedByUserId = actor;
      appliedAt = now;
    } else status = Status.REJECTED;
  }

  private void requireRequested() {
    if (status != Status.REQUESTED)
      throw new IllegalStateException("Only a requested amendment can be decided.");
  }

  private static String requireReason(String value) {
    String result = requireText(value, "Amendment reason");
    if (result.length() < 10)
      throw new IllegalArgumentException("Amendment reason must contain at least 10 characters.");
    return result;
  }

  private static String requireJson(String value, String label) {
    return requireText(value, label);
  }

  private static String requireText(String value, String label) {
    if (value == null || value.isBlank())
      throw new IllegalArgumentException(label + " is required.");
    return value.trim();
  }

  public RegistrationSession getRegistrationSession() {
    return registrationSession;
  }

  public int getAmendmentNumber() {
    return amendmentNumber;
  }

  public Status getStatus() {
    return status;
  }

  public String getReason() {
    return reason;
  }

  public String getBeforeModulesJson() {
    return beforeModulesJson;
  }

  public String getProposedModulesJson() {
    return proposedModulesJson;
  }

  public RegistrationWindow getRegistrationWindow() {
    return registrationWindow;
  }

  public String getEligibilityEvidenceJson() {
    return eligibilityEvidenceJson;
  }

  public Instant getEligibilityCheckedAt() {
    return eligibilityCheckedAt;
  }

  public RegistrationOverride getRegistrationOverride() {
    return registrationOverride;
  }

  public boolean isApprovalRequired() {
    return approvalRequired;
  }

  public UUID getRequestedByUserId() {
    return requestedByUserId;
  }

  public Instant getRequestedAt() {
    return requestedAt;
  }

  public UUID getDecidedByUserId() {
    return decidedByUserId;
  }

  public Instant getDecidedAt() {
    return decidedAt;
  }

  public String getDecisionReason() {
    return decisionReason;
  }

  public UUID getAppliedByUserId() {
    return appliedByUserId;
  }

  public Instant getAppliedAt() {
    return appliedAt;
  }
}
