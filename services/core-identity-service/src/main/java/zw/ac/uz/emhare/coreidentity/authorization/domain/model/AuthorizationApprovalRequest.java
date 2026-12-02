package zw.ac.uz.emhare.coreidentity.authorization.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.envers.Audited;
import org.hibernate.type.SqlTypes;
import zw.ac.uz.emhare.common.persistence.AuditableEntity;

/** Durable maker-checker request for a sensitive authorization change. @author Tinashe K */
@Audited
@Entity
@SQLRestriction("deleted_at IS NULL")
@Table(name = "authorization_approval_requests")
public class AuthorizationApprovalRequest extends AuditableEntity {

  public enum Status {
    PENDING,
    APPROVED,
    REJECTED
  }

  @Column(name = "target_type", nullable = false, length = 40)
  private String targetType;

  @Column(name = "target_id", nullable = false)
  private UUID targetId;

  @Column(name = "action_code", nullable = false, length = 60)
  private String actionCode;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 30)
  private Status status;

  @Column(name = "requested_by_user_id", nullable = false)
  private UUID requestedByUserId;

  @Column(name = "requested_at", nullable = false)
  private Instant requestedAt;

  @Column(name = "decided_by_user_id")
  private UUID decidedByUserId;

  @Column(name = "decided_at")
  private Instant decidedAt;

  @Column(name = "decision_comment", length = 1000)
  private String decisionComment;

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "request_snapshot", nullable = false, columnDefinition = "jsonb")
  private Map<String, Object> requestSnapshot;

  protected AuthorizationApprovalRequest() {}

  public AuthorizationApprovalRequest(
      String targetType,
      UUID targetId,
      String actionCode,
      UUID requestedByUserId,
      Instant requestedAt,
      Map<String, Object> requestSnapshot) {
    this.targetType = requireText(targetType, "Approval target type");
    if (targetId == null || requestedByUserId == null || requestedAt == null) {
      throw new IllegalArgumentException(
          "Approval target, requester, and request time are required.");
    }
    this.targetId = targetId;
    this.actionCode = requireText(actionCode, "Approval action");
    this.requestedByUserId = requestedByUserId;
    this.requestedAt = requestedAt;
    this.requestSnapshot =
        requestSnapshot == null ? new LinkedHashMap<>() : new LinkedHashMap<>(requestSnapshot);
    this.status = Status.PENDING;
  }

  public void decide(UUID checkerId, boolean approved, String comment, Instant now) {
    decide(checkerId, approved, comment, now, false);
  }

  /** ADR-0023: with {@code selfApprovalAllowed}, the requester may decide their own request. */
  public void decide(
      UUID checkerId, boolean approved, String comment, Instant now, boolean selfApprovalAllowed) {
    if (status != Status.PENDING) {
      throw new IllegalStateException("Approval request has already been decided.");
    }
    if (checkerId == null || (!selfApprovalAllowed && checkerId.equals(requestedByUserId))) {
      throw new IllegalStateException(
          "A different administrator must decide the approval request.");
    }
    decidedByUserId = checkerId;
    decidedAt = now;
    decisionComment = comment == null || comment.isBlank() ? null : comment.trim();
    status = approved ? Status.APPROVED : Status.REJECTED;
  }

  public String getTargetType() {
    return targetType;
  }

  public UUID getTargetId() {
    return targetId;
  }

  public String getActionCode() {
    return actionCode;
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

  public UUID getDecidedByUserId() {
    return decidedByUserId;
  }

  public String getDecisionComment() {
    return decisionComment;
  }

  public Map<String, Object> getRequestSnapshot() {
    return Map.copyOf(requestSnapshot);
  }

  private static String requireText(String value, String label) {
    if (value == null || value.isBlank()) {
      throw new IllegalArgumentException(label + " is required.");
    }
    return value.trim();
  }
}
