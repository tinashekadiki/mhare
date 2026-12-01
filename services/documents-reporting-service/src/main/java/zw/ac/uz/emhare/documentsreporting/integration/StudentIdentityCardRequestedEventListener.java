package zw.ac.uz.emhare.documentsreporting.integration;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;
import zw.ac.uz.emhare.common.messaging.EmhareMessagingTopology;
import zw.ac.uz.emhare.common.messaging.StudentIdentityCardRequestedEvent;
import zw.ac.uz.emhare.documentsreporting.document.infrastructure.persistence.GeneratedDocumentRepository;
import zw.ac.uz.emhare.documentsreporting.document.infrastructure.persistence.model.GeneratedDocument;
import zw.ac.uz.emhare.documentsreporting.infrastructure.messaging.model.DocumentsReportingIntegrationInbox;
import zw.ac.uz.emhare.documentsreporting.infrastructure.persistence.messaging.DocumentsReportingIntegrationInboxRepository;

/** Materialises an immutable official-card request exactly once. @author Tinashe K */
@Component
public class StudentIdentityCardRequestedEventListener {
  private final DocumentsReportingIntegrationInboxRepository inboxRepository;
  private final GeneratedDocumentRepository documentRepository;
  private final DocumentVerificationOutboxService outboxService;
  private final ObjectMapper objectMapper;
  private final Clock clock;

  public StudentIdentityCardRequestedEventListener(
      DocumentsReportingIntegrationInboxRepository inboxRepository,
      GeneratedDocumentRepository documentRepository,
      DocumentVerificationOutboxService outboxService,
      ObjectMapper objectMapper,
      Clock clock) {
    this.inboxRepository = inboxRepository;
    this.documentRepository = documentRepository;
    this.outboxService = outboxService;
    this.objectMapper = objectMapper;
    this.clock = clock;
  }

  @RabbitListener(queues = EmhareMessagingTopology.STUDENT_IDENTITY_CARD_REQUESTED_DOCUMENTS_QUEUE)
  @Transactional
  public void receive(Message message) {
    String payload = new String(message.getBody(), StandardCharsets.UTF_8);
    StudentIdentityCardRequestedEvent event;
    try {
      event = objectMapper.readValue(payload, StudentIdentityCardRequestedEvent.class);
    } catch (JacksonException exception) {
      throw new IllegalArgumentException("Student identity-card request is invalid.", exception);
    }
    validate(event);
    var existingInbox = inboxRepository.findById(event.eventId());
    if (existingInbox.isPresent() && existingInbox.get().getProcessedAt() != null) {
      return;
    }
    DocumentsReportingIntegrationInbox inbox =
        existingInbox.orElseGet(
            () ->
                inboxRepository.save(
                    new DocumentsReportingIntegrationInbox(
                        event.eventId(),
                        EmhareMessagingTopology.STUDENT_IDENTITY_CARD_REQUESTED_EVENT,
                        "student-records-service",
                        payload,
                        clock.instant())));
    GeneratedDocument document =
        documentRepository
            .findBySourceStudentIdentityCardIdAndSourceProgressionDecisionVersionAndDeletedAtIsNull(
                event.identityCardId(), event.cardVersion())
            .orElseGet(
                () -> documentRepository.save(new GeneratedDocument(event, clock.instant())));
    if (document.getStatus() == GeneratedDocument.Status.STORED) {
      outboxService.enqueueStudentIdentityCardStored(document);
    }
    inbox.markProcessed(clock.instant());
  }

  private void validate(StudentIdentityCardRequestedEvent event) {
    if (event == null
        || event.eventId() == null
        || event.schemaVersion() != StudentIdentityCardRequestedEvent.CURRENT_SCHEMA_VERSION
        || event.occurredAt() == null
        || event.identityCardId() == null
        || event.cardVersion() < 1
        || event.studentId() == null
        || event.ownerUserId() == null
        || event.studentNumber() == null
        || event.studentNumber().isBlank()
        || event.cardholderName() == null
        || event.cardholderName().isBlank()
        || event.programmeId() == null
        || event.programmeVersionId() == null
        || event.barcodePayload() == null
        || event.barcodePayload().isBlank()
        || event.issueDate() == null
        || event.expiryDate() == null
        || event.requestedByUserId() == null) {
      throw new IllegalArgumentException(
          "Student identity-card request is invalid or unsupported.");
    }
  }
}
