package zw.ac.uz.emhare.coreidentity.authorization;

import java.time.Instant;
import java.util.UUID;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationKeycloakSyncEvent;

/**
 * @author Tinashe K
 */
public record AuthorizationSyncSummary(
    UUID id,
    String aggregateType,
    UUID aggregateId,
    String actionCode,
    String status,
    int attemptCount,
    Instant nextAttemptAt,
    String lastError) {
  static AuthorizationSyncSummary from(AuthorizationKeycloakSyncEvent event) {
    return new AuthorizationSyncSummary(
        event.getId(),
        event.getAggregateType(),
        event.getAggregateId(),
        event.getActionCode(),
        event.getStatus(),
        event.getAttemptCount(),
        event.getNextAttemptAt(),
        event.getLastError());
  }
}
