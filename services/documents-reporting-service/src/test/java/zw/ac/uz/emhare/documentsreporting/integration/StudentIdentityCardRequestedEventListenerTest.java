package zw.ac.uz.emhare.documentsreporting.integration;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import tools.jackson.databind.ObjectMapper;
import zw.ac.uz.emhare.common.messaging.StudentIdentityCardRequestedEvent;
import zw.ac.uz.emhare.documentsreporting.document.infrastructure.persistence.GeneratedDocumentRepository;
import zw.ac.uz.emhare.documentsreporting.document.infrastructure.persistence.model.GeneratedDocument;
import zw.ac.uz.emhare.documentsreporting.infrastructure.messaging.model.DocumentsReportingIntegrationInbox;
import zw.ac.uz.emhare.documentsreporting.infrastructure.persistence.messaging.DocumentsReportingIntegrationInboxRepository;

/** Student identity-card request validation, idempotency, and stored evidence. @author Tinashe K */
class StudentIdentityCardRequestedEventListenerTest {
  private static final Instant NOW = Instant.parse("2026-09-02T09:00:00Z");
  private final ObjectMapper objectMapper = new ObjectMapper();

  @Test
  void duplicateRequestMaterialisesOneDocumentAndStoredDocumentReemitsEvidence() throws Exception {
    var inboxes = mock(DocumentsReportingIntegrationInboxRepository.class);
    var documents = mock(GeneratedDocumentRepository.class);
    var outbox = mock(DocumentVerificationOutboxService.class);
    var claimed = mock(DocumentsReportingIntegrationInbox.class);
    var processed = mock(DocumentsReportingIntegrationInbox.class);
    var stored = mock(GeneratedDocument.class);
    var event = validEvent();
    when(processed.getProcessedAt()).thenReturn(NOW);
    when(inboxes.findById(event.eventId())).thenReturn(Optional.empty(), Optional.of(processed));
    when(inboxes.save(any(DocumentsReportingIntegrationInbox.class))).thenReturn(claimed);
    when(documents
            .findBySourceStudentIdentityCardIdAndSourceProgressionDecisionVersionAndDeletedAtIsNull(
                event.identityCardId(), event.cardVersion()))
        .thenReturn(Optional.of(stored));
    when(stored.getStatus()).thenReturn(GeneratedDocument.Status.STORED);
    var listener = listener(inboxes, documents, outbox);
    Message message = new Message(objectMapper.writeValueAsBytes(event));

    listener.receive(message);
    listener.receive(message);

    verify(documents, never()).save(any());
    verify(outbox).enqueueStudentIdentityCardStored(stored);
    verify(claimed).markProcessed(NOW);
  }

  @Test
  void newRequestCreatesOneQueuedDocumentWithoutPublishingStoredEvidence() throws Exception {
    var inboxes = mock(DocumentsReportingIntegrationInboxRepository.class);
    var documents = mock(GeneratedDocumentRepository.class);
    var outbox = mock(DocumentVerificationOutboxService.class);
    var claimed = mock(DocumentsReportingIntegrationInbox.class);
    var event = validEvent();
    when(inboxes.findById(event.eventId())).thenReturn(Optional.empty());
    when(inboxes.save(any(DocumentsReportingIntegrationInbox.class))).thenReturn(claimed);
    when(documents
            .findBySourceStudentIdentityCardIdAndSourceProgressionDecisionVersionAndDeletedAtIsNull(
                event.identityCardId(), event.cardVersion()))
        .thenReturn(Optional.empty());
    when(documents.save(any(GeneratedDocument.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));

    listener(inboxes, documents, outbox)
        .receive(new Message(objectMapper.writeValueAsBytes(event)));

    verify(documents).save(any(GeneratedDocument.class));
    verify(outbox, never()).enqueueStudentIdentityCardStored(any());
    verify(claimed).markProcessed(NOW);
  }

  @Test
  void malformedAndIncompleteSnapshotsFailBeforeInboxClaiming() throws Exception {
    var inboxes = mock(DocumentsReportingIntegrationInboxRepository.class);
    var listener =
        listener(
            inboxes,
            mock(GeneratedDocumentRepository.class),
            mock(DocumentVerificationOutboxService.class));

    assertThrows(
        IllegalArgumentException.class, () -> listener.receive(new Message("not-json".getBytes())));
    for (StudentIdentityCardRequestedEvent event : invalidEvents()) {
      assertThrows(
          IllegalArgumentException.class,
          () -> listener.receive(new Message(objectMapper.writeValueAsBytes(event))));
    }
    invalidEvents()
        .subList(3, 14)
        .forEach(
            event ->
                assertThrows(
                    IllegalArgumentException.class, () -> new GeneratedDocument(event, NOW)));
    verify(inboxes, never()).save(any());
  }

  private StudentIdentityCardRequestedEventListener listener(
      DocumentsReportingIntegrationInboxRepository inboxes,
      GeneratedDocumentRepository documents,
      DocumentVerificationOutboxService outbox) {
    return new StudentIdentityCardRequestedEventListener(
        inboxes, documents, outbox, objectMapper, Clock.fixed(NOW, ZoneOffset.UTC));
  }

  private java.util.List<StudentIdentityCardRequestedEvent> invalidEvents() {
    StudentIdentityCardRequestedEvent valid = validEvent();
    return java.util.List.of(
        copy(
            valid,
            null,
            valid.schemaVersion(),
            valid.occurredAt(),
            valid.identityCardId(),
            1,
            valid.studentId(),
            valid.ownerUserId(),
            valid.studentNumber(),
            valid.cardholderName(),
            valid.programmeId(),
            valid.programmeVersionId(),
            valid.barcodePayload(),
            valid.issueDate(),
            valid.expiryDate(),
            valid.requestedByUserId()),
        copy(
            valid,
            valid.eventId(),
            99,
            valid.occurredAt(),
            valid.identityCardId(),
            1,
            valid.studentId(),
            valid.ownerUserId(),
            valid.studentNumber(),
            valid.cardholderName(),
            valid.programmeId(),
            valid.programmeVersionId(),
            valid.barcodePayload(),
            valid.issueDate(),
            valid.expiryDate(),
            valid.requestedByUserId()),
        copy(
            valid,
            valid.eventId(),
            1,
            null,
            valid.identityCardId(),
            1,
            valid.studentId(),
            valid.ownerUserId(),
            valid.studentNumber(),
            valid.cardholderName(),
            valid.programmeId(),
            valid.programmeVersionId(),
            valid.barcodePayload(),
            valid.issueDate(),
            valid.expiryDate(),
            valid.requestedByUserId()),
        copy(
            valid,
            valid.eventId(),
            1,
            valid.occurredAt(),
            null,
            1,
            valid.studentId(),
            valid.ownerUserId(),
            valid.studentNumber(),
            valid.cardholderName(),
            valid.programmeId(),
            valid.programmeVersionId(),
            valid.barcodePayload(),
            valid.issueDate(),
            valid.expiryDate(),
            valid.requestedByUserId()),
        copy(
            valid,
            valid.eventId(),
            1,
            valid.occurredAt(),
            valid.identityCardId(),
            0,
            valid.studentId(),
            valid.ownerUserId(),
            valid.studentNumber(),
            valid.cardholderName(),
            valid.programmeId(),
            valid.programmeVersionId(),
            valid.barcodePayload(),
            valid.issueDate(),
            valid.expiryDate(),
            valid.requestedByUserId()),
        copy(
            valid,
            valid.eventId(),
            1,
            valid.occurredAt(),
            valid.identityCardId(),
            1,
            null,
            valid.ownerUserId(),
            valid.studentNumber(),
            valid.cardholderName(),
            valid.programmeId(),
            valid.programmeVersionId(),
            valid.barcodePayload(),
            valid.issueDate(),
            valid.expiryDate(),
            valid.requestedByUserId()),
        copy(
            valid,
            valid.eventId(),
            1,
            valid.occurredAt(),
            valid.identityCardId(),
            1,
            valid.studentId(),
            null,
            valid.studentNumber(),
            valid.cardholderName(),
            valid.programmeId(),
            valid.programmeVersionId(),
            valid.barcodePayload(),
            valid.issueDate(),
            valid.expiryDate(),
            valid.requestedByUserId()),
        copy(
            valid,
            valid.eventId(),
            1,
            valid.occurredAt(),
            valid.identityCardId(),
            1,
            valid.studentId(),
            valid.ownerUserId(),
            " ",
            valid.cardholderName(),
            valid.programmeId(),
            valid.programmeVersionId(),
            valid.barcodePayload(),
            valid.issueDate(),
            valid.expiryDate(),
            valid.requestedByUserId()),
        copy(
            valid,
            valid.eventId(),
            1,
            valid.occurredAt(),
            valid.identityCardId(),
            1,
            valid.studentId(),
            valid.ownerUserId(),
            valid.studentNumber(),
            " ",
            valid.programmeId(),
            valid.programmeVersionId(),
            valid.barcodePayload(),
            valid.issueDate(),
            valid.expiryDate(),
            valid.requestedByUserId()),
        copy(
            valid,
            valid.eventId(),
            1,
            valid.occurredAt(),
            valid.identityCardId(),
            1,
            valid.studentId(),
            valid.ownerUserId(),
            valid.studentNumber(),
            valid.cardholderName(),
            null,
            valid.programmeVersionId(),
            valid.barcodePayload(),
            valid.issueDate(),
            valid.expiryDate(),
            valid.requestedByUserId()),
        copy(
            valid,
            valid.eventId(),
            1,
            valid.occurredAt(),
            valid.identityCardId(),
            1,
            valid.studentId(),
            valid.ownerUserId(),
            valid.studentNumber(),
            valid.cardholderName(),
            valid.programmeId(),
            null,
            valid.barcodePayload(),
            valid.issueDate(),
            valid.expiryDate(),
            valid.requestedByUserId()),
        copy(
            valid,
            valid.eventId(),
            1,
            valid.occurredAt(),
            valid.identityCardId(),
            1,
            valid.studentId(),
            valid.ownerUserId(),
            valid.studentNumber(),
            valid.cardholderName(),
            valid.programmeId(),
            valid.programmeVersionId(),
            " ",
            valid.issueDate(),
            valid.expiryDate(),
            valid.requestedByUserId()),
        copy(
            valid,
            valid.eventId(),
            1,
            valid.occurredAt(),
            valid.identityCardId(),
            1,
            valid.studentId(),
            valid.ownerUserId(),
            valid.studentNumber(),
            valid.cardholderName(),
            valid.programmeId(),
            valid.programmeVersionId(),
            valid.barcodePayload(),
            null,
            valid.expiryDate(),
            valid.requestedByUserId()),
        copy(
            valid,
            valid.eventId(),
            1,
            valid.occurredAt(),
            valid.identityCardId(),
            1,
            valid.studentId(),
            valid.ownerUserId(),
            valid.studentNumber(),
            valid.cardholderName(),
            valid.programmeId(),
            valid.programmeVersionId(),
            valid.barcodePayload(),
            valid.issueDate(),
            null,
            valid.requestedByUserId()),
        copy(
            valid,
            valid.eventId(),
            1,
            valid.occurredAt(),
            valid.identityCardId(),
            1,
            valid.studentId(),
            valid.ownerUserId(),
            valid.studentNumber(),
            valid.cardholderName(),
            valid.programmeId(),
            valid.programmeVersionId(),
            valid.barcodePayload(),
            valid.issueDate(),
            valid.expiryDate(),
            null));
  }

  private StudentIdentityCardRequestedEvent copy(
      StudentIdentityCardRequestedEvent source,
      UUID eventId,
      int schemaVersion,
      Instant occurredAt,
      UUID cardId,
      int cardVersion,
      UUID studentId,
      UUID ownerId,
      String studentNumber,
      String cardholderName,
      UUID programmeId,
      UUID programmeVersionId,
      String barcode,
      LocalDate issueDate,
      LocalDate expiryDate,
      UUID requestedBy) {
    return new StudentIdentityCardRequestedEvent(
        eventId,
        schemaVersion,
        occurredAt,
        cardId,
        cardVersion,
        studentId,
        ownerId,
        studentNumber,
        cardholderName,
        programmeId,
        programmeVersionId,
        source.programmeCode(),
        source.programmeName(),
        source.academicUnitCode(),
        source.academicUnitName(),
        source.photoDocumentId(),
        barcode,
        issueDate,
        expiryDate,
        requestedBy);
  }

  private StudentIdentityCardRequestedEvent validEvent() {
    return new StudentIdentityCardRequestedEvent(
        UUID.randomUUID(),
        1,
        NOW,
        UUID.randomUUID(),
        1,
        UUID.randomUUID(),
        UUID.randomUUID(),
        "R260001A",
        "Tariro Moyo",
        UUID.randomUUID(),
        UUID.randomUUID(),
        "BSC-CS",
        "Computer Science",
        "COMP",
        "Faculty of Computer Engineering",
        UUID.randomUUID(),
        "SID:R260001A:1",
        LocalDate.of(2026, 9, 2),
        LocalDate.of(2027, 9, 1),
        UUID.randomUUID());
  }
}
