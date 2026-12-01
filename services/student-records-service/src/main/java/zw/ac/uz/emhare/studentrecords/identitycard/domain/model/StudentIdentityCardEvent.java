package zw.ac.uz.emhare.studentrecords.identitycard.domain.model;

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
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.envers.Audited;
import zw.ac.uz.emhare.common.persistence.AuditableEntity;

/** Append-only student identity-card lifecycle evidence. @author Tinashe K */
@Audited
@Entity
@SQLRestriction("deleted_at IS NULL")
@Table(name = "student_identity_card_events")
public class StudentIdentityCardEvent extends AuditableEntity {
  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "identity_card_id", nullable = false)
  private StudentIdentityCard identityCard;

  @Enumerated(EnumType.STRING)
  @Column(name = "event_type", nullable = false, length = 30)
  private StudentIdentityCardEventType eventType;

  @Enumerated(EnumType.STRING)
  @Column(name = "from_status", length = 30)
  private StudentIdentityCardStatus fromStatus;

  @Enumerated(EnumType.STRING)
  @Column(name = "to_status", nullable = false, length = 30)
  private StudentIdentityCardStatus toStatus;

  @Column(nullable = false, length = 1000)
  private String reason;

  @Column(name = "changed_by_user_id")
  private UUID changedByUserId;

  @Column(name = "changed_at", nullable = false)
  private Instant changedAt;

  protected StudentIdentityCardEvent() {}

  public StudentIdentityCardEvent(
      StudentIdentityCard identityCard,
      StudentIdentityCardEventType eventType,
      StudentIdentityCardStatus fromStatus,
      StudentIdentityCardStatus toStatus,
      String reason,
      UUID changedByUserId,
      Instant changedAt) {
    if (identityCard == null || eventType == null || toStatus == null || changedAt == null) {
      throw new IllegalArgumentException("Card, event type, status, and event time are required.");
    }
    if (reason == null || reason.isBlank()) {
      throw new IllegalArgumentException("Identity-card event reason is required.");
    }
    this.identityCard = identityCard;
    this.eventType = eventType;
    this.fromStatus = fromStatus;
    this.toStatus = toStatus;
    this.reason = reason.trim();
    this.changedByUserId = changedByUserId;
    this.changedAt = changedAt;
  }
}
