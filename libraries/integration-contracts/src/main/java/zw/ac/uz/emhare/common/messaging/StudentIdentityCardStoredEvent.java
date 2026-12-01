package zw.ac.uz.emhare.common.messaging;

import java.time.Instant;
import java.util.UUID;

/** Confirms storage of one generated official student identity card. @author Tinashe K */
public record StudentIdentityCardStoredEvent(
    UUID eventId,
    int schemaVersion,
    Instant occurredAt,
    UUID identityCardId,
    int cardVersion,
    UUID generatedDocumentId,
    String documentNumber,
    String checksumSha256,
    Instant storedAt) {
  public static final int CURRENT_SCHEMA_VERSION = 1;
}
