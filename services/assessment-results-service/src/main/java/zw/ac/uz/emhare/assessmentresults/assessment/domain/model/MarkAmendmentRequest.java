package zw.ac.uz.emhare.assessmentresults.assessment.domain.model;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.envers.Audited;
import zw.ac.uz.emhare.assessmentresults.assessment.*;
import zw.ac.uz.emhare.assessmentresults.assessment.domain.model.AssessmentEnums.AmendmentStatus;
import zw.ac.uz.emhare.common.persistence.MakerCheckerEntity;

/**
 * @author Tinashe K
 */
@Audited
@Entity
@Table(name = "mark_amendment_requests")
@SQLRestriction("deleted_at IS NULL")
public class MarkAmendmentRequest extends MakerCheckerEntity {
  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "original_mark_id")
  private StudentAssessmentMark originalMark;

  @Column(name = "proposed_score", nullable = false, precision = 8, scale = 2)
  private BigDecimal proposedScore;

  @Column(nullable = false, length = 1000)
  private String reason;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 20)
  private AmendmentStatus status;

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

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "replacement_mark_id")
  private StudentAssessmentMark replacementMark;

  protected MarkAmendmentRequest() {}

  public MarkAmendmentRequest(
      StudentAssessmentMark mark, BigDecimal score, String reason, UUID actor, Instant now) {
    if (mark.getStatus() != AssessmentEnums.MarkStatus.SUBMITTED)
      throw new IllegalStateException("Only a submitted mark can enter amendment workflow.");
    if (score == null
        || score.signum() < 0
        || score.compareTo(mark.getAssessmentComponent().getMaximumMark()) > 0)
      throw new IllegalArgumentException(
          "Proposed score must be between zero and the component maximum mark.");
    originalMark = mark;
    proposedScore = score;
    this.reason = AssessmentScheme.requireText(reason, "Amendment reason");
    requestedByUserId = actor;
    requestedAt = now;
    status = AmendmentStatus.REQUESTED;
  }

  public StudentAssessmentMark prepareApprovedReplacement(
      long expectedVersion, UUID actor, Instant now) {
    requirePending(expectedVersion);
    if (!canDecide(actor, requestedByUserId)) throw new IllegalStateException(CHECKER_MESSAGE);
    StudentAssessmentMark replacement =
        StudentAssessmentMark.amendment(originalMark, proposedScore, actor, now);
    replacement.submit(actor, now, replacement.getVersion());
    originalMark.supersede();
    return replacement;
  }

  public void approveWithReplacement(
      StudentAssessmentMark replacement, UUID actor, String reason, Instant now) {
    if (status != AmendmentStatus.REQUESTED || replacement == null)
      throw new IllegalStateException("A requested amendment and replacement mark are required.");
    requireAmendmentChecker(actor);
    status = AmendmentStatus.APPROVED;
    decidedByUserId = actor;
    decidedAt = now;
    decisionReason = AssessmentScheme.requireText(reason, "Decision reason");
    replacementMark = replacement;
  }

  public void reject(UUID actor, String reason, Instant now, long expectedVersion) {
    requirePending(expectedVersion);
    requireAmendmentChecker(actor);
    status = AmendmentStatus.REJECTED;
    decidedByUserId = actor;
    decidedAt = now;
    decisionReason = AssessmentScheme.requireText(reason, "Decision reason");
  }

  private static final String CHECKER_MESSAGE =
      "The requester cannot decide the same mark amendment.";

  private void requireAmendmentChecker(UUID actor) {
    requireDecisionActor("decision", actor, CHECKER_MESSAGE, requestedByUserId);
  }

  private void requirePending(long expected) {
    if (getVersion() != expected)
      throw new IllegalStateException(
          "Amendment request was changed by another user. Refresh before retrying.");
    if (status != AmendmentStatus.REQUESTED)
      throw new IllegalStateException("Only a requested amendment can be decided.");
  }

  public StudentAssessmentMark getOriginalMark() {
    return originalMark;
  }

  public BigDecimal getProposedScore() {
    return proposedScore;
  }

  public String getReason() {
    return reason;
  }

  public AmendmentStatus getStatus() {
    return status;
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

  public StudentAssessmentMark getReplacementMark() {
    return replacementMark;
  }
}
