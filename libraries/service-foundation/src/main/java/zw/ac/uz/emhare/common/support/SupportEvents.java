package zw.ac.uz.emhare.common.support;

import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.event.Level;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Log outbox state only after commit. Never pass payloads, provider replies or exception
 * text. @author Tinashe K
 */
public final class SupportEvents {
  private static final Logger LOG = LoggerFactory.getLogger(SupportEvents.class);

  private SupportEvents() {}

  /** Capture just the support reference, never credentials or unrelated caller MDC. */
  public static Runnable correlated(Runnable work) {
    String captured = org.slf4j.MDC.get("correlationId");
    return () -> {
      String previous = org.slf4j.MDC.get("correlationId");
      try {
        setReference(captured);
        work.run();
      } finally {
        setReference(previous);
      }
    };
  }

  private static void setReference(String id) {
    if (id == null) org.slf4j.MDC.remove("correlationId");
    else org.slf4j.MDC.put("correlationId", id);
  }

  public static void outbox(UUID eventId, String eventType, String status, int failedAttempts) {
    if (TransactionSynchronizationManager.isSynchronizationActive()) {
      TransactionSynchronizationManager.registerSynchronization(
          new TransactionSynchronization() {
            @Override
            public void afterCommit() {
              record(eventId, eventType, status, failedAttempts);
            }
          });
    } else record(eventId, eventType, status, failedAttempts);
  }

  private static void record(UUID id, String type, String status, int failedAttempts) {
    Level level =
        "DEAD".equals(status)
            ? Level.ERROR
            : "PENDING".equals(status) && failedAttempts > 0 ? Level.WARN : Level.INFO;
    LOG.atLevel(level)
        .addKeyValue("event", "messaging.outbox")
        .addKeyValue("eventId", id)
        .addKeyValue("eventType", type)
        .addKeyValue("outcome", status)
        .addKeyValue("failedAttempts", failedAttempts)
        .log("Outbox {} is {} after {} failed attempts", type, status, failedAttempts);
  }

  public static void job(String operation, UUID jobId, String outcome, Throwable failure) {
    var event =
        LOG.atLevel(failure == null ? Level.INFO : Level.WARN)
            .addKeyValue("event", "background.job")
            .addKeyValue("jobId", jobId)
            .addKeyValue("operation", operation)
            .addKeyValue("outcome", outcome);
    if (failure != null) event.addKeyValue("errorType", failure.getClass().getSimpleName());
    event.log("{} {}", operation, outcome);
  }
}
