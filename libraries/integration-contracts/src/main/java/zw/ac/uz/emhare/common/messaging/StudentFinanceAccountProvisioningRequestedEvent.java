package zw.ac.uz.emhare.common.messaging;

import java.time.Instant;
import java.util.UUID;

/**
 * @author Tinashe K
 */
public record StudentFinanceAccountProvisioningRequestedEvent(
    UUID eventId,
    int schemaVersion,
    Instant occurredAt,
    UUID conversionRequestId,
    UUID studentId,
    String studentNumber,
    UUID userId,
    UUID sourceOfferId,
    String primaryEmail,
    UUID verifiedOriginalOfferId) {
  public StudentFinanceAccountProvisioningRequestedEvent(
      UUID eventId,
      int schemaVersion,
      Instant occurredAt,
      UUID conversionRequestId,
      UUID studentId,
      String studentNumber,
      UUID userId,
      UUID sourceOfferId,
      String primaryEmail) {
    this(
        eventId,
        schemaVersion,
        occurredAt,
        conversionRequestId,
        studentId,
        studentNumber,
        userId,
        sourceOfferId,
        primaryEmail,
        null);
  }

  public UUID accountOrigin() {
    return verifiedOriginalOfferId == null ? sourceOfferId : verifiedOriginalOfferId;
  }

  public static final int CURRENT_SCHEMA_VERSION = 2;
}
