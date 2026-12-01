package zw.ac.uz.emhare.common.messaging;

import java.time.Instant;
import java.util.UUID;

/**
 * Documents and Reporting gave up generating an offer-letter PDF after its final retry. Admissions
 * marks the requested document version failed so staff see the reason and can generate again.
 *
 * @author Tinashe K
 */
public record OfferLetterGenerationFailedEvent(
        UUID eventId,
        int schemaVersion,
        Instant occurredAt,
        UUID offerId,
        long offerVersion,
        int documentVersion,
        UUID generatedDocumentId,
        String documentNumber,
        String failureReason,
        Instant failedAt) {
    public static final int CURRENT_SCHEMA_VERSION = 1;
}
