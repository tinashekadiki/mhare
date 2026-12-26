package zw.ac.uz.emhare.common.persistence;

import java.util.Optional;
import java.util.UUID;
import org.slf4j.MDC;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

public final class EmhareRevisionContext {

  private static final ThreadLocal<String> correlationId = new ThreadLocal<>();
  private static final ThreadLocal<String> reason = new ThreadLocal<>();
  private static volatile String serviceName = "unknown-service";

  private EmhareRevisionContext() {}

  public static void setServiceName(String configuredServiceName) {
    if (configuredServiceName != null && !configuredServiceName.isBlank()) {
      serviceName = configuredServiceName;
    }
  }

  public static String getServiceName() {
    return serviceName;
  }

  public static Optional<String> getCorrelationId() {
    String requestCorrelationId = correlationId.get();
    return Optional.ofNullable(
        requestCorrelationId == null ? MDC.get("correlationId") : requestCorrelationId);
  }

  public static Optional<String> getReason() {
    return Optional.ofNullable(reason.get());
  }

  public static void setRequestMetadata(String requestCorrelationId, String revisionReason) {
    correlationId.set(requestCorrelationId);
    reason.set(revisionReason);
    // Envers creates the revision at commit, after the service has cleared its request context.
    // Spring suspends these callbacks with the transaction and discards them on completion.
    if (revisionReason != null && TransactionSynchronizationManager.isSynchronizationActive()) {
      TransactionSynchronizationManager.registerSynchronization(
          new RevisionDescription(revisionReason));
    }
  }

  private record RevisionDescription(String text) implements TransactionSynchronization {}

  static Optional<String> transactionReason() {
    if (!TransactionSynchronizationManager.isSynchronizationActive()) return Optional.empty();
    return TransactionSynchronizationManager.getSynchronizations().reversed().stream()
        .filter(RevisionDescription.class::isInstance)
        .map(RevisionDescription.class::cast)
        .map(RevisionDescription::text)
        .findFirst();
  }

  public static void clearRequestMetadata() {
    correlationId.remove();
    reason.remove();
  }

  private static final ThreadLocal<UUID> backgroundActor = new ThreadLocal<>();

  /** Audit only. Never creates a login or grants permissions to a worker. */
  public static void runAsBackgroundActor(UUID actor, Runnable task) {
    UUID previous = backgroundActor.get();
    backgroundActor.set(actor);
    try {
      task.run();
    } finally {
      if (previous == null) backgroundActor.remove();
      else backgroundActor.set(previous);
    }
  }

  static Optional<UUID> backgroundActor() {
    return Optional.ofNullable(backgroundActor.get());
  }
}
