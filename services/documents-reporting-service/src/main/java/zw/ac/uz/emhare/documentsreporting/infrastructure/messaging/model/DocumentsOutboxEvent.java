package zw.ac.uz.emhare.documentsreporting.infrastructure.messaging.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import zw.ac.uz.emhare.documentsreporting.integration.*;

/**
 * @author Tinashe K
 */
@Entity
@Table(name = "integration_outbox")
public class DocumentsOutboxEvent {

  private static final int MAXIMUM_ATTEMPTS = 20;

  @Id private UUID id;

  @Column(name = "event_type", nullable = false, length = 160)
  private String eventType;

  @Column(name = "routing_key", nullable = false, length = 160)
  private String routingKey;

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(nullable = false, columnDefinition = "jsonb")
  private String payload;

  @Column(name = "occurred_at", nullable = false)
  private Instant occurredAt;

  @Column(nullable = false, length = 20)
  private String status;

  @Column(name = "attempt_count", nullable = false)
  private int attemptCount;

  @Column(name = "next_attempt_at", nullable = false)
  private Instant nextAttemptAt;

  @Column(name = "published_at")
  private Instant publishedAt;

  @Column(name = "last_error", length = 1000)
  private String lastError;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  @Column(name = "updated_at", nullable = false)
  private Instant updatedAt;

  @Version
  @Column(nullable = false)
  private long version;

  protected DocumentsOutboxEvent() {}

  public DocumentsOutboxEvent(
      UUID id, String eventType, String routingKey, String payload, Instant occurredAt) {
    this.id = id;
    this.eventType = eventType;
    this.routingKey = routingKey;
    this.payload = payload;
    this.occurredAt = occurredAt;
    this.status = "PENDING";
    this.nextAttemptAt = occurredAt;
    this.createdAt = occurredAt;
    this.updatedAt = occurredAt;
  }

  public void markPublished(Instant publishedAt) {
    status = "PUBLISHED";
    this.publishedAt = publishedAt;
    lastError = null;
    updatedAt = publishedAt;
  }

  public void scheduleRetry(Instant failedAt, RuntimeException exception) {
    attemptCount++;
    String message = exception.getMessage();
    lastError =
        (message == null || message.isBlank())
            ? exception.getClass().getSimpleName()
            : exception.getClass().getSimpleName() + ": " + message;
    if (lastError.length() > 1000) lastError = lastError.substring(0, 1000);
    status = attemptCount >= MAXIMUM_ATTEMPTS ? "DEAD" : "PENDING";
    nextAttemptAt =
        attemptCount >= MAXIMUM_ATTEMPTS
            ? failedAt
            : failedAt.plus(Math.min(300L, 1L << Math.min(attemptCount, 8)), ChronoUnit.SECONDS);
    updatedAt = failedAt;
  }

  public UUID getId() {
    return id;
  }

  public String getEventType() {
    return eventType;
  }

  public String getRoutingKey() {
    return routingKey;
  }

  public String getPayload() {
    return payload;
  }

  @jakarta.persistence.PostPersist
  @jakarta.persistence.PostUpdate
  private void recordDeliveryState() {
    zw.ac.uz.emhare.common.support.SupportEvents.outbox(id, eventType, status, attemptCount);
  }
}
