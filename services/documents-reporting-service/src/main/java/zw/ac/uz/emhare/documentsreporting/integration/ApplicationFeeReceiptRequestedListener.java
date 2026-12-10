package zw.ac.uz.emhare.documentsreporting.integration;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;
import zw.ac.uz.emhare.common.messaging.ApplicationFeeReceiptRequested;
import zw.ac.uz.emhare.common.messaging.EmhareMessagingTopology;
import zw.ac.uz.emhare.documentsreporting.document.infrastructure.persistence.GeneratedDocumentRepository;
import zw.ac.uz.emhare.documentsreporting.document.infrastructure.persistence.model.GeneratedDocument;
import zw.ac.uz.emhare.documentsreporting.infrastructure.messaging.model.DocumentsReportingIntegrationInbox;
import zw.ac.uz.emhare.documentsreporting.infrastructure.persistence.messaging.DocumentsReportingIntegrationInboxRepository;

/** Materialises an immutable official receipt request exactly once. @author Tinashe K */
@Component
public class ApplicationFeeReceiptRequestedListener {
  private final DocumentsReportingIntegrationInboxRepository inboxRepository;
  private final GeneratedDocumentRepository documentRepository;
  private final DocumentVerificationOutboxService outboxService;
  private final ObjectMapper objectMapper;
  private final Clock clock;

  public ApplicationFeeReceiptRequestedListener(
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

  @RabbitListener(queues = EmhareMessagingTopology.APPLICATION_FEE_RECEIPT_DOCUMENTS_QUEUE)
  @Transactional
  public void receive(Message message) {
    String payload = new String(message.getBody(), StandardCharsets.UTF_8);
    ApplicationFeeReceiptRequested event;
    try {
      event = objectMapper.readValue(payload, ApplicationFeeReceiptRequested.class);
    } catch (JacksonException exception) {
      throw new IllegalArgumentException("Application fee receipt request is invalid.", exception);
    }
    java.util.Objects.requireNonNull(event, "Receipt request is required.");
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
                        EmhareMessagingTopology.APPLICATION_FEE_RECEIPT_REQUESTED_EVENT,
                        "finance-service",
                        payload,
                        clock.instant())));
    GeneratedDocument document =
        documentRepository
            .findBySourceFinanceReceiptIdAndDeletedAtIsNull(event.receiptId())
            .orElseGet(
                () -> documentRepository.save(new GeneratedDocument(event, clock.instant())));
    if (document.getStatus() == GeneratedDocument.Status.STORED) {
      outboxService.enqueueApplicationFeeReceiptStored(document);
    }
    inbox.markProcessed(clock.instant());
  }
}
