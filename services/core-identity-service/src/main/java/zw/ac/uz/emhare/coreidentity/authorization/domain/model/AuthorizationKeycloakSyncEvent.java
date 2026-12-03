package zw.ac.uz.emhare.coreidentity.authorization.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.envers.Audited;
import org.hibernate.type.SqlTypes;
import zw.ac.uz.emhare.common.persistence.AuditableEntity;

/** Durable idempotent work item for the non-authoritative Keycloak projection. @author Tinashe K */
@Audited
@Entity
@SQLRestriction("deleted_at IS NULL")
@Table(
    name = "authorization_keycloak_sync_outbox",
    uniqueConstraints =
        @UniqueConstraint(
            name = "uk_authorization_keycloak_sync_idempotency",
            columnNames = {"aggregate_type", "aggregate_id", "action_code", "expected_checksum"}))
public class AuthorizationKeycloakSyncEvent extends AuditableEntity {

  @Column(name = "aggregate_type", nullable = false, length = 40)
  private String aggregateType;

  @Column(name = "aggregate_id", nullable = false)
  private UUID aggregateId;

  @Column(name = "action_code", nullable = false, length = 60)
  private String actionCode;

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(nullable = false, columnDefinition = "jsonb")
  private Map<String, Object> payload;

  @Column(name = "expected_checksum", nullable = false, length = 128)
  private String expectedChecksum;

  @Column(nullable = false, length = 20)
  private String status;

  @Column(name = "attempt_count", nullable = false)
  private int attemptCount;

  @Column(name = "next_attempt_at", nullable = false)
  private Instant nextAttemptAt;

  @Column(name = "processed_at")
  private Instant processedAt;

  @Column(name = "last_error", length = 2000)
  private String lastError;

  protected AuthorizationKeycloakSyncEvent() {}

  public AuthorizationKeycloakSyncEvent(
      String aggregateType,
      UUID aggregateId,
      String actionCode,
      Map<String, Object> payload,
      String expectedChecksum,
      Instant now) {
    this.aggregateType = requireText(aggregateType, "Sync aggregate type");
    if (aggregateId == null) {
      throw new IllegalArgumentException("Sync aggregate id is required.");
    }
    this.aggregateId = aggregateId;
    this.actionCode = requireText(actionCode, "Sync action");
    this.payload = payload == null ? new LinkedHashMap<>() : new LinkedHashMap<>(payload);
    this.expectedChecksum = requireText(expectedChecksum, "Sync checksum");
    this.status = "PENDING";
    this.nextAttemptAt = now;
  }

  public void markProcessing() {
    status = "PROCESSING";
  }

  public void markSynced(Instant now) {
    status = "SYNCED";
    processedAt = now;
    lastError = null;
  }

  public void markDrifted(String details, Instant now) {
    status = "DRIFTED";
    lastError = truncate(details);
    nextAttemptAt = now;
  }

  public void markReconciled(Instant now) {
    if (!"SYNCED".equals(status)) {
      throw new IllegalStateException("Only a synchronized projection can be reconciled.");
    }
    processedAt = java.util.Objects.requireNonNull(now);
  }

  public void retryNow(Instant now) {
    if ("SYNCED".equals(status)) {
      throw new IllegalStateException("A synchronized projection does not need retrying.");
    }
    status = "PENDING";
    nextAttemptAt = now;
    lastError = null;
  }

  /** Sends this projection to Keycloak again, including one that already synchronized. */
  public void requestResynchronization(Instant now) {
    if ("PROCESSING".equals(status)) {
      return;
    }
    status = "PENDING";
    nextAttemptAt = java.util.Objects.requireNonNull(now);
    lastError = null;
  }

  public void scheduleRetry(Throwable throwable, Instant now) {
    attemptCount++;
    status = "FAILED";
    lastError =
        truncate(throwable == null ? "Unknown synchronization failure" : throwable.getMessage());
    nextAttemptAt = now.plus(Math.min(900L, 1L << Math.min(attemptCount, 9)), ChronoUnit.SECONDS);
  }

  public String getAggregateType() {
    return aggregateType;
  }

  public UUID getAggregateId() {
    return aggregateId;
  }

  public String getActionCode() {
    return actionCode;
  }

  public Map<String, Object> getPayload() {
    return Map.copyOf(payload);
  }

  public String getExpectedChecksum() {
    return expectedChecksum;
  }

  public String getStatus() {
    return status;
  }

  public int getAttemptCount() {
    return attemptCount;
  }

  public Instant getNextAttemptAt() {
    return nextAttemptAt;
  }

  public Instant getProcessedAt() {
    return processedAt;
  }

  public String getLastError() {
    return lastError;
  }

  private static String truncate(String value) {
    String normalized =
        value == null || value.isBlank() ? "Unknown synchronization failure" : value;
    return normalized.length() <= 2000 ? normalized : normalized.substring(0, 2000);
  }

  private static String requireText(String value, String label) {
    if (value == null || value.isBlank()) {
      throw new IllegalArgumentException(label + " is required.");
    }
    return value.trim();
  }
}
