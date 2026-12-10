package zw.ac.uz.emhare.documentsreporting.integration;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.core.Message;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.ObjectMapper;
import zw.ac.uz.emhare.common.messaging.*;
import zw.ac.uz.emhare.documentsreporting.document.infrastructure.persistence.GeneratedDocumentRepository;
import zw.ac.uz.emhare.documentsreporting.document.infrastructure.persistence.model.GeneratedDocument;
import zw.ac.uz.emhare.documentsreporting.infrastructure.messaging.model.*;
import zw.ac.uz.emhare.documentsreporting.infrastructure.persistence.messaging.*;

/** Finance receipt redelivery and proof of storage. @author Tinashe K */
class ApplicationFeeReceiptDocumentWorkflowTest {
  final Instant now = Instant.parse("2026-12-09T12:00:00Z");
  final Clock clock = Clock.fixed(now, ZoneOffset.UTC);
  final ObjectMapper json = new ObjectMapper();
  final ApplicationFeeReceiptRequested request =
      new ApplicationFeeReceiptRequested(
          UUID.randomUUID(),
          1,
          now,
          UUID.randomUUID(),
          UUID.randomUUID(),
          "R-001",
          "APP-001",
          "BANK",
          "DEP-123",
          new BigDecimal("25.00"),
          "USD",
          now);
  final DocumentsReportingIntegrationInboxRepository inbox =
      mock(DocumentsReportingIntegrationInboxRepository.class);
  final GeneratedDocumentRepository documents = mock(GeneratedDocumentRepository.class);
  final DocumentsOutboxEventRepository publications = mock(DocumentsOutboxEventRepository.class);
  final DocumentVerificationOutboxService outbox =
      new DocumentVerificationOutboxService(publications, json, clock);
  final ApplicationFeeReceiptRequestedListener listener =
      new ApplicationFeeReceiptRequestedListener(inbox, documents, outbox, json, clock);

  Message message() {
    return new Message(json.writeValueAsBytes(request));
  }

  @Test
  void newRequestCreatesOnePendingDocumentAndProcessedRedeliveryDoesNothing() {
    when(inbox.save(any())).thenAnswer(call -> call.getArgument(0));
    when(documents.save(any())).thenAnswer(call -> call.getArgument(0));
    listener.receive(message());
    var received = ArgumentCaptor.forClass(DocumentsReportingIntegrationInbox.class);
    var created = ArgumentCaptor.forClass(GeneratedDocument.class);
    verify(inbox).save(received.capture());
    verify(documents).save(created.capture());
    assertThat(created.getValue().getReceiptSnapshot()).isEqualTo(request);
    assertThat(
            received
                .getValue()
                .hasEnvelope(
                    EmhareMessagingTopology.APPLICATION_FEE_RECEIPT_REQUESTED_EVENT,
                    "finance-service"))
        .isTrue();
    assertThat(received.getValue().getProcessedAt()).isEqualTo(now);
    when(inbox.findById(request.eventId())).thenReturn(Optional.of(received.getValue()));
    clearInvocations(documents);
    listener.receive(message());
    verifyNoInteractions(documents, publications);
  }

  @Test
  void recoveredStoredReceiptPublishesTheSameDocumentExactlyOnce() {
    var pending =
        new DocumentsReportingIntegrationInbox(
            request.eventId(),
            EmhareMessagingTopology.APPLICATION_FEE_RECEIPT_REQUESTED_EVENT,
            "finance-service",
            json.writeValueAsString(request),
            now);
    var document = new GeneratedDocument(request, now);
    UUID documentId = UUID.randomUUID();
    ReflectionTestUtils.setField(document, "id", documentId);
    document.beginGeneration(now);
    document.markStored("receipts", "application/R-001.pdf", "v1", "sha256", 128, 1, now);
    when(inbox.findById(request.eventId())).thenReturn(Optional.of(pending));
    when(documents.findBySourceFinanceReceiptIdAndDeletedAtIsNull(request.receiptId()))
        .thenReturn(Optional.of(document));
    UUID eventId =
        UUID.nameUUIDFromBytes(
            ("application-fee-receipt-stored:" + request.receiptId())
                .getBytes(StandardCharsets.UTF_8));
    when(publications.existsById(eventId)).thenReturn(false, true);
    listener.receive(message());
    outbox.enqueueApplicationFeeReceiptStored(document);
    verify(documents, never()).save(any());
    assertThat(pending.getProcessedAt()).isEqualTo(now);
    var publication = ArgumentCaptor.forClass(DocumentsOutboxEvent.class);
    verify(publications).save(publication.capture());
    assertThat(publication.getValue().getRoutingKey())
        .isEqualTo(EmhareMessagingTopology.APPLICATION_FEE_RECEIPT_STORED_EVENT);
    assertThat(
            json.readValue(publication.getValue().getPayload(), ApplicationFeeReceiptStored.class))
        .isEqualTo(
            new ApplicationFeeReceiptStored(
                eventId, 1, request.receiptId(), request.receiptNumber(), documentId, now));
  }

  @Test
  void missingOrUnstoredReceiptsNeverPublishStorageEvidence() {
    assertThatIllegalStateException()
        .isThrownBy(() -> outbox.enqueueApplicationFeeReceiptStored(mock(GeneratedDocument.class)));
    assertThatIllegalStateException()
        .isThrownBy(
            () -> outbox.enqueueApplicationFeeReceiptStored(new GeneratedDocument(request, now)));
    verifyNoInteractions(publications);
  }

  @Test
  void malformedOrEmptyEventsDoNotCreateBusinessRecords() {
    assertThatIllegalArgumentException()
        .isThrownBy(() -> listener.receive(new Message("{".getBytes(StandardCharsets.UTF_8))));
    assertThatNullPointerException()
        .isThrownBy(() -> listener.receive(new Message("null".getBytes(StandardCharsets.UTF_8))));
    verifyNoInteractions(inbox, documents, publications);
  }
}
