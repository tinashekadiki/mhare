package zw.ac.uz.emhare.studentrecords.transfer.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.envers.Audited;
import org.hibernate.type.SqlTypes;
import zw.ac.uz.emhare.common.persistence.MakerCheckerEntity;

/** One immutable stage in a programme-transfer decision route. @author Tinashe K */
@Audited
@Entity
@Table(name = "programme_transfer_decisions")
@SQLRestriction("deleted_at IS NULL")
public class ProgrammeTransferDecision extends MakerCheckerEntity {

  public enum Stage {
    CURRENT_DEPARTMENT_REVIEW,
    TARGET_DEPARTMENT_REVIEW,
    CURRENT_FACULTY_APPROVAL,
    TARGET_FACULTY_APPROVAL,
    REGISTRY_CREDIT_EVALUATION,
    REGISTRY_FINAL_APPROVAL
  }

  public enum Status {
    PENDING,
    APPROVED,
    REJECTED,
    SKIPPED
  }

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "programme_transfer_request_id", nullable = false)
  private ProgrammeTransferRequest transferRequest;

  @Enumerated(EnumType.STRING)
  @Column(name = "decision_stage", nullable = false, length = 40)
  private Stage decisionStage;

  @Column(name = "stage_order", nullable = false)
  private int stageOrder;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 20)
  private Status status;

  @Column(name = "required_capability", nullable = false, length = 100)
  private String requiredCapability;

  @Column(name = "decision_by_user_id")
  private UUID decisionByUserId;

  @Column(name = "decision_at")
  private Instant decisionAt;

  @Column(name = "decision_reason", length = 1000)
  private String decisionReason;

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "evidence_json", nullable = false, columnDefinition = "jsonb")
  private String evidenceJson;

  protected ProgrammeTransferDecision() {}

  public ProgrammeTransferDecision(
      ProgrammeTransferRequest transferRequest,
      Stage decisionStage,
      int stageOrder,
      String requiredCapability,
      boolean skipped) {
    if (stageOrder < 1)
      throw new IllegalArgumentException("Transfer stage order must be positive.");
    this.transferRequest = java.util.Objects.requireNonNull(transferRequest);
    this.decisionStage = java.util.Objects.requireNonNull(decisionStage);
    this.stageOrder = stageOrder;
    this.requiredCapability = requireText(requiredCapability, "Required capability");
    this.status = skipped ? Status.SKIPPED : Status.PENDING;
    this.evidenceJson = "{}";
  }

  public void decide(
      boolean approve, UUID actor, String reason, String evidenceJson, Instant decidedAt) {
    if (status != Status.PENDING) {
      throw new IllegalStateException("Only the pending transfer stage can be decided.");
    }
    if (!recordDecisionIfAllowed("decision", actor, transferRequest.getRequestedByUserId())) {
      throw new IllegalStateException(
          "A programme-transfer stage must be decided by another authorised user.");
    }
    String validatedReason = requireText(reason, "Decision reason");
    String validatedEvidence = evidenceJson == null ? "{}" : evidenceJson;
    Instant validatedDecisionTime = java.util.Objects.requireNonNull(decidedAt);
    this.status = approve ? Status.APPROVED : Status.REJECTED;
    this.decisionByUserId = actor;
    this.decisionReason = validatedReason;
    this.evidenceJson = validatedEvidence;
    this.decisionAt = validatedDecisionTime;
  }

  private static String requireText(String value, String label) {
    if (value == null || value.isBlank()) {
      throw new IllegalArgumentException(label + " is required.");
    }
    return value.trim();
  }

  public ProgrammeTransferRequest getTransferRequest() {
    return transferRequest;
  }

  public Stage getDecisionStage() {
    return decisionStage;
  }

  public int getStageOrder() {
    return stageOrder;
  }

  public Status getStatus() {
    return status;
  }

  public String getRequiredCapability() {
    return requiredCapability;
  }

  public UUID getDecisionByUserId() {
    return decisionByUserId;
  }

  public Instant getDecisionAt() {
    return decisionAt;
  }

  public String getDecisionReason() {
    return decisionReason;
  }

  public String getEvidenceJson() {
    return evidenceJson;
  }
}
