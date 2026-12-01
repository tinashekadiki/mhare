package zw.ac.uz.emhare.documentsreporting.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.ObjectMapper;
import zw.ac.uz.emhare.common.messaging.DocumentVerificationChangedEvent;
import zw.ac.uz.emhare.common.messaging.EmhareMessagingTopology;
import zw.ac.uz.emhare.documentsreporting.document.infrastructure.persistence.model.GeneratedDocument;
import zw.ac.uz.emhare.documentsreporting.infrastructure.messaging.model.DocumentsOutboxEvent;
import zw.ac.uz.emhare.documentsreporting.infrastructure.persistence.messaging.DocumentsOutboxEventRepository;
import zw.ac.uz.emhare.documentsreporting.upload.domain.model.UploadedDocument;

/**
 * @author Tinashe K
 */
class DocumentVerificationOutboxServiceTest {

  @Test
  void rejectionCreatesOneDeterministicAuditableOutboxEvent() throws Exception {
    DocumentsOutboxEventRepository repository =
        org.mockito.Mockito.mock(DocumentsOutboxEventRepository.class);
    when(repository.existsById(any(UUID.class))).thenReturn(false, true);
    when(repository.save(any(DocumentsOutboxEvent.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));
    Instant occurredAt = Instant.parse("2026-08-08T18:30:00Z");
    ObjectMapper objectMapper = new ObjectMapper();
    DocumentVerificationOutboxService service =
        new DocumentVerificationOutboxService(
            repository, objectMapper, Clock.fixed(occurredAt, ZoneOffset.UTC));
    UUID documentId = UUID.randomUUID();
    UUID ownerId = UUID.randomUUID();
    UUID verifierId = UUID.randomUUID();
    UploadedDocument document = pendingDocument(documentId, ownerId);
    document.reject(verifierId, "The identity number is not readable.", 0, occurredAt);

    service.enqueue(document);
    service.enqueue(document);

    ArgumentCaptor<DocumentsOutboxEvent> outboxCaptor =
        ArgumentCaptor.forClass(DocumentsOutboxEvent.class);
    verify(repository, times(1)).save(outboxCaptor.capture());
    DocumentsOutboxEvent outboxEvent = outboxCaptor.getValue();
    assertEquals(
        EmhareMessagingTopology.DOCUMENT_VERIFICATION_CHANGED_EVENT, outboxEvent.getEventType());
    assertEquals(
        EmhareMessagingTopology.DOCUMENT_VERIFICATION_CHANGED_EVENT, outboxEvent.getRoutingKey());
    DocumentVerificationChangedEvent event =
        objectMapper.readValue(outboxEvent.getPayload(), DocumentVerificationChangedEvent.class);
    assertEquals(outboxEvent.getId(), event.eventId());
    assertEquals(occurredAt, event.occurredAt());
    assertEquals(documentId, event.documentId());
    assertEquals("APPLICATION", event.ownerType());
    assertEquals(ownerId, event.ownerId());
    assertEquals("NATIONAL_ID", event.documentTypeCode());
    assertEquals("REJECTED", event.verificationStatus());
    assertEquals(verifierId, event.verifiedByUserId());
    assertEquals("The identity number is not readable.", event.rejectionReason());
    assertEquals(0, event.documentVersion());
  }

  @Test
  void existingEventIsNotWrittenAgain() {
    DocumentsOutboxEventRepository repository =
        org.mockito.Mockito.mock(DocumentsOutboxEventRepository.class);
    when(repository.existsById(any(UUID.class))).thenReturn(true);
    DocumentVerificationOutboxService service =
        new DocumentVerificationOutboxService(repository, new ObjectMapper(), Clock.systemUTC());

    service.enqueue(pendingDocument(UUID.randomUUID(), UUID.randomUUID()));

    verify(repository, never()).save(any(DocumentsOutboxEvent.class));
  }

  @Test
  void storedIdentityCardIsPublishedOnceAndRejectsWrongDocumentState() {
    DocumentsOutboxEventRepository repository =
        org.mockito.Mockito.mock(DocumentsOutboxEventRepository.class);
    when(repository.existsById(any(UUID.class))).thenReturn(false, true);
    GeneratedDocument storedCard =
        generatedDocument(
            GeneratedDocument.DocumentType.STUDENT_ID_CARD, GeneratedDocument.Status.STORED);
    DocumentVerificationOutboxService service = service(repository, new ObjectMapper());

    service.enqueueStudentIdentityCardStored(storedCard);
    service.enqueueStudentIdentityCardStored(storedCard);

    verify(repository, times(1)).save(any(DocumentsOutboxEvent.class));
    GeneratedDocument wrongType =
        generatedDocument(
            GeneratedDocument.DocumentType.OFFER_LETTER, GeneratedDocument.Status.STORED);
    GeneratedDocument wrongState =
        generatedDocument(
            GeneratedDocument.DocumentType.STUDENT_ID_CARD, GeneratedDocument.Status.REQUESTED);
    assertThrows(
        IllegalStateException.class, () -> service.enqueueStudentIdentityCardStored(wrongType));
    assertThrows(
        IllegalStateException.class, () -> service.enqueueStudentIdentityCardStored(wrongState));
  }

  @Test
  void registrationReportCompletionMustMatchStoredOrFailedStateAndIsIdempotent() {
    DocumentsOutboxEventRepository repository =
        org.mockito.Mockito.mock(DocumentsOutboxEventRepository.class);
    when(repository.existsById(any(UUID.class))).thenReturn(false, false, true);
    DocumentVerificationOutboxService service = service(repository, new ObjectMapper());
    GeneratedDocument stored =
        generatedDocument(
            GeneratedDocument.DocumentType.REGISTRATION_REPORT, GeneratedDocument.Status.STORED);
    GeneratedDocument failed =
        generatedDocument(
            GeneratedDocument.DocumentType.REGISTRATION_REPORT, GeneratedDocument.Status.FAILED);

    service.enqueueRegistrationReportStored(stored, true, null);
    service.enqueueRegistrationReportStored(failed, false, "Rendering failed");
    service.enqueueRegistrationReportStored(stored, true, null);

    verify(repository, times(2)).save(any(DocumentsOutboxEvent.class));
    assertThrows(
        IllegalStateException.class,
        () ->
            service.enqueueRegistrationReportStored(
                generatedDocument(
                    GeneratedDocument.DocumentType.OFFER_LETTER, GeneratedDocument.Status.STORED),
                true,
                null));
    assertThrows(
        IllegalStateException.class,
        () -> service.enqueueRegistrationReportStored(failed, true, null));
    assertThrows(
        IllegalStateException.class,
        () -> service.enqueueRegistrationReportStored(stored, false, "wrong state"));
  }

  @Test
  void serializationFailureIsReportedWithoutWritingAnOutboxRow() throws Exception {
    DocumentsOutboxEventRepository repository =
        org.mockito.Mockito.mock(DocumentsOutboxEventRepository.class);
    ObjectMapper mapper = org.mockito.Mockito.mock(ObjectMapper.class);
    when(repository.existsById(any(UUID.class))).thenReturn(false);
    when(mapper.writeValueAsString(any()))
        .thenThrow(new tools.jackson.core.JacksonException("boom") {});
    DocumentVerificationOutboxService service = service(repository, mapper);

    assertThrows(
        IllegalStateException.class,
        () ->
            service.enqueueStudentIdentityCardStored(
                generatedDocument(
                    GeneratedDocument.DocumentType.STUDENT_ID_CARD,
                    GeneratedDocument.Status.STORED)));
    verify(repository, never()).save(any());
  }

  private DocumentVerificationOutboxService service(
      DocumentsOutboxEventRepository repository, ObjectMapper mapper) {
    return new DocumentVerificationOutboxService(
        repository, mapper, Clock.fixed(Instant.parse("2026-09-02T10:00:00Z"), ZoneOffset.UTC));
  }

  private GeneratedDocument generatedDocument(
      GeneratedDocument.DocumentType documentType, GeneratedDocument.Status status) {
    GeneratedDocument document = org.mockito.Mockito.mock(GeneratedDocument.class);
    when(document.getId()).thenReturn(UUID.randomUUID());
    when(document.getVersion()).thenReturn(3L);
    when(document.getDocumentType()).thenReturn(documentType);
    when(document.getStatus()).thenReturn(status);
    when(document.getSourceStudentIdentityCardId()).thenReturn(UUID.randomUUID());
    when(document.getSourceStudentIdentityCardVersion()).thenReturn(2);
    when(document.getSourceRegistrationReportRequestId()).thenReturn(UUID.randomUUID());
    when(document.getDocumentNumber()).thenReturn("DOC-1");
    when(document.getChecksumSha256()).thenReturn("a".repeat(64));
    when(document.getGeneratedAt()).thenReturn(Instant.parse("2026-09-02T09:30:00Z"));
    return document;
  }

  private UploadedDocument pendingDocument(UUID documentId, UUID ownerId) {
    UploadedDocument document =
        new UploadedDocument(
            UploadedDocument.OwnerType.APPLICATION,
            ownerId,
            "NATIONAL_ID",
            "identity.pdf",
            "documents",
            "uploads/application/identity.pdf",
            "object-version-1",
            "application/pdf",
            100,
            "a".repeat(64),
            UUID.randomUUID(),
            Instant.parse("2026-08-08T18:00:00Z"),
            null);
    ReflectionTestUtils.setField(document, "id", documentId);
    return document;
  }
}
