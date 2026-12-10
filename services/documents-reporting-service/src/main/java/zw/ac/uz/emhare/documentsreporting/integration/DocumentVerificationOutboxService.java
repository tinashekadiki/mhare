package zw.ac.uz.emhare.documentsreporting.integration;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Service;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;
import zw.ac.uz.emhare.common.messaging.DocumentVerificationChangedEvent;
import zw.ac.uz.emhare.common.messaging.EmhareMessagingTopology;
import zw.ac.uz.emhare.common.messaging.OfferLetterStoredEvent;
import zw.ac.uz.emhare.common.messaging.RegistrationReportStoredEvent;
import zw.ac.uz.emhare.common.messaging.StudentIdentityCardStoredEvent;
import zw.ac.uz.emhare.documentsreporting.document.infrastructure.persistence.model.GeneratedDocument;
import zw.ac.uz.emhare.documentsreporting.infrastructure.messaging.model.DocumentsOutboxEvent;
import zw.ac.uz.emhare.documentsreporting.infrastructure.persistence.messaging.DocumentsOutboxEventRepository;
import zw.ac.uz.emhare.documentsreporting.upload.domain.model.UploadedDocument;

/**
 * @author Tinashe K
 */
@Service
public class DocumentVerificationOutboxService {
  private final DocumentsOutboxEventRepository repository;
  private final ObjectMapper objectMapper;
  private final Clock clock;

  public DocumentVerificationOutboxService(
      DocumentsOutboxEventRepository repository, ObjectMapper objectMapper, Clock clock) {
    this.repository = repository;
    this.objectMapper = objectMapper;
    this.clock = clock;
  }

  public void enqueue(UploadedDocument document) {
    String eventIdentity =
        "document-verification:" + document.getId() + ":" + document.getVersion();
    UUID eventId =
        UUID.nameUUIDFromBytes(eventIdentity.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    if (repository.existsById(eventId)) return;
    Instant occurredAt = clock.instant();
    DocumentVerificationChangedEvent event =
        new DocumentVerificationChangedEvent(
            eventId,
            DocumentVerificationChangedEvent.CURRENT_SCHEMA_VERSION,
            occurredAt,
            document.getId(),
            document.getOwnerType().name(),
            document.getOwnerId(),
            document.getDocumentTypeCode(),
            document.getVerificationStatus().name(),
            document.getVerifiedByUserId(),
            document.getVerifiedAt(),
            document.getVerificationComment(),
            document.getRejectionReason(),
            document.getVersion());
    repository.save(
        new DocumentsOutboxEvent(
            eventId,
            EmhareMessagingTopology.DOCUMENT_VERIFICATION_CHANGED_EVENT,
            EmhareMessagingTopology.DOCUMENT_VERIFICATION_CHANGED_EVENT,
            serialize(event),
            occurredAt));
  }

  public void enqueueOfferLetterStored(GeneratedDocument document) {
    var offer = document.getOfferLetter();
    String identity =
        "offer-letter-stored:v"
            + OfferLetterStoredEvent.CURRENT_SCHEMA_VERSION
            + ":"
            + document.getId()
            + ":"
            + document.getVersion();
    UUID eventId =
        UUID.nameUUIDFromBytes(identity.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    if (repository.existsById(eventId)) return;
    Instant occurredAt = clock.instant();
    OfferLetterStoredEvent event =
        new OfferLetterStoredEvent(
            eventId,
            OfferLetterStoredEvent.CURRENT_SCHEMA_VERSION,
            occurredAt,
            offer.getOfferId(),
            offer.getOfferVersion(),
            offer.getDocumentVersion(),
            document.getId(),
            document.getDocumentNumber(),
            document.getStorageBucket(),
            document.getStorageKey(),
            document.getChecksumSha256(),
            document.getGeneratedAt());
    repository.save(
        new DocumentsOutboxEvent(
            eventId,
            EmhareMessagingTopology.OFFER_LETTER_STORED_EVENT,
            EmhareMessagingTopology.OFFER_LETTER_STORED_EVENT,
            serializeObject(event),
            occurredAt));
  }

  public void enqueueOfferLetterGenerationFailed(GeneratedDocument document) {
    var offer = document.getOfferLetter();
    String identity =
        "offer-letter-generation-failed:v"
            + zw.ac.uz.emhare.common.messaging.OfferLetterGenerationFailedEvent
                .CURRENT_SCHEMA_VERSION
            + ":"
            + document.getId();
    UUID eventId =
        UUID.nameUUIDFromBytes(identity.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    if (repository.existsById(eventId)) return;
    Instant occurredAt = clock.instant();
    var event =
        new zw.ac.uz.emhare.common.messaging.OfferLetterGenerationFailedEvent(
            eventId,
            zw.ac.uz.emhare.common.messaging.OfferLetterGenerationFailedEvent
                .CURRENT_SCHEMA_VERSION,
            occurredAt,
            offer.getOfferId(),
            offer.getOfferVersion(),
            offer.getDocumentVersion(),
            document.getId(),
            document.getDocumentNumber(),
            document.getLastFailureReason(),
            occurredAt);
    repository.save(
        new DocumentsOutboxEvent(
            eventId,
            EmhareMessagingTopology.OFFER_LETTER_GENERATION_FAILED_EVENT,
            EmhareMessagingTopology.OFFER_LETTER_GENERATION_FAILED_EVENT,
            serializeObject(event),
            occurredAt));
  }

  public void enqueueApplicationFeeReceiptStored(GeneratedDocument document) {
    var receipt = document.getReceiptSnapshot();
    if (receipt == null || document.getStatus() != GeneratedDocument.Status.STORED)
      throw new IllegalStateException("Receipt has not been stored.");
    UUID eventId =
        UUID.nameUUIDFromBytes(
            ("application-fee-receipt-stored:" + receipt.receiptId())
                .getBytes(java.nio.charset.StandardCharsets.UTF_8));
    if (repository.existsById(eventId)) return;
    var event =
        new zw.ac.uz.emhare.common.messaging.ApplicationFeeReceiptStored(
            eventId,
            1,
            receipt.receiptId(),
            document.getDocumentNumber(),
            document.getId(),
            document.getGeneratedAt());
    var routing = EmhareMessagingTopology.APPLICATION_FEE_RECEIPT_STORED_EVENT;
    repository.save(
        new DocumentsOutboxEvent(
            eventId, routing, routing, serializeObject(event), clock.instant()));
  }

  public void enqueueStudentIdentityCardStored(GeneratedDocument document) {
    if (document.getDocumentType() != GeneratedDocument.DocumentType.STUDENT_ID_CARD
        || document.getStatus() != GeneratedDocument.Status.STORED) {
      throw new IllegalStateException("Only a stored student identity card can be published.");
    }
    String identity =
        "student-identity-card-stored:v"
            + StudentIdentityCardStoredEvent.CURRENT_SCHEMA_VERSION
            + ":"
            + document.getId()
            + ":"
            + document.getVersion();
    UUID eventId =
        UUID.nameUUIDFromBytes(identity.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    if (repository.existsById(eventId)) return;
    Instant occurredAt = clock.instant();
    StudentIdentityCardStoredEvent event =
        new StudentIdentityCardStoredEvent(
            eventId,
            StudentIdentityCardStoredEvent.CURRENT_SCHEMA_VERSION,
            occurredAt,
            document.getSourceStudentIdentityCardId(),
            document.getSourceStudentIdentityCardVersion(),
            document.getId(),
            document.getDocumentNumber(),
            document.getChecksumSha256(),
            document.getGeneratedAt());
    repository.save(
        new DocumentsOutboxEvent(
            eventId,
            EmhareMessagingTopology.STUDENT_IDENTITY_CARD_STORED_EVENT,
            EmhareMessagingTopology.STUDENT_IDENTITY_CARD_STORED_EVENT,
            serializeObject(event),
            occurredAt));
  }

  public void enqueueRegistrationReportStored(
      GeneratedDocument document, boolean stored, String failureReason) {
    if (document.getDocumentType() != GeneratedDocument.DocumentType.REGISTRATION_REPORT
        || (stored && document.getStatus() != GeneratedDocument.Status.STORED)
        || (!stored && document.getStatus() != GeneratedDocument.Status.FAILED)) {
      throw new IllegalStateException(
          "Registration report completion must match the generated document state.");
    }
    String identity =
        "registration-report-stored:v"
            + RegistrationReportStoredEvent.CURRENT_SCHEMA_VERSION
            + ":"
            + document.getId()
            + ":"
            + document.getVersion()
            + ":"
            + stored;
    UUID eventId =
        UUID.nameUUIDFromBytes(identity.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    if (repository.existsById(eventId)) return;
    Instant occurredAt = clock.instant();
    RegistrationReportStoredEvent event =
        new RegistrationReportStoredEvent(
            eventId,
            RegistrationReportStoredEvent.CURRENT_SCHEMA_VERSION,
            occurredAt,
            document.getSourceRegistrationReportRequestId(),
            document.getId(),
            stored,
            failureReason);
    repository.save(
        new DocumentsOutboxEvent(
            eventId,
            EmhareMessagingTopology.REGISTRATION_REPORT_STORED_EVENT,
            EmhareMessagingTopology.REGISTRATION_REPORT_STORED_EVENT,
            serializeObject(event),
            occurredAt));
  }

  private String serialize(DocumentVerificationChangedEvent event) {
    return serializeObject(event);
  }

  private String serializeObject(Object event) {
    try {
      return objectMapper.writeValueAsString(event);
    } catch (JacksonException exception) {
      throw new IllegalStateException(
          "Document verification event could not be serialized.", exception);
    }
  }
}
