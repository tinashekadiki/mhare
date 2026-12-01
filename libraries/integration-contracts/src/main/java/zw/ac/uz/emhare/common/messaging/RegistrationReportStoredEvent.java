package zw.ac.uz.emhare.common.messaging;

import java.time.Instant;
import java.util.UUID;

/** Documents-owned completion result for a registration report. @author Tinashe K */
public record RegistrationReportStoredEvent(
    UUID eventId,
    int schemaVersion,
    Instant occurredAt,
    UUID reportRequestId,
    UUID generatedDocumentId,
    boolean stored,
    String failureReason) {
  public static final int CURRENT_SCHEMA_VERSION = 1;
}
