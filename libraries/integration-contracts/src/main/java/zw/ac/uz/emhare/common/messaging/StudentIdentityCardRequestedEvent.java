package zw.ac.uz.emhare.common.messaging;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** Requests generation of one versioned official student identity card. @author Tinashe K */
public record StudentIdentityCardRequestedEvent(
    UUID eventId,
    int schemaVersion,
    Instant occurredAt,
    UUID identityCardId,
    int cardVersion,
    UUID studentId,
    UUID ownerUserId,
    String studentNumber,
    String cardholderName,
    UUID programmeId,
    UUID programmeVersionId,
    String programmeCode,
    String programmeName,
    String academicUnitCode,
    String academicUnitName,
    UUID photoDocumentId,
    String barcodePayload,
    LocalDate issueDate,
    LocalDate expiryDate,
    UUID requestedByUserId) {
  public static final int CURRENT_SCHEMA_VERSION = 1;
}
