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
import zw.ac.uz.emhare.common.messaging.RegistrationReportRequestedEvent;
import zw.ac.uz.emhare.documentsreporting.document.infrastructure.persistence.GeneratedDocumentRepository;
import zw.ac.uz.emhare.documentsreporting.document.infrastructure.persistence.model.GeneratedDocument;
import zw.ac.uz.emhare.documentsreporting.infrastructure.messaging.model.DocumentsReportingIntegrationInbox;
import zw.ac.uz.emhare.documentsreporting.infrastructure.persistence.messaging.DocumentsReportingIntegrationInboxRepository;

/** Materialises a bounded immutable registration-report request exactly once. @author Tinashe K */
@Component
public class RegistrationReportRequestedEventListener {
  private static final int MAXIMUM_ROWS = 10_000;
  private static final int MAXIMUM_COLUMNS = 64;
  private final DocumentsReportingIntegrationInboxRepository inboxRepository;
  private final GeneratedDocumentRepository documentRepository;
  private final DocumentVerificationOutboxService outboxService;
  private final ObjectMapper objectMapper;
  private final Clock clock;

  public RegistrationReportRequestedEventListener(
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

  @RabbitListener(queues = EmhareMessagingTopology.REGISTRATION_REPORT_REQUESTED_DOCUMENTS_QUEUE)
  @Transactional
  public void receive(Message message) {
    String payload = new String(message.getBody(), StandardCharsets.UTF_8);
    RegistrationReportRequestedEvent event;
    try {
      event = objectMapper.readValue(payload, RegistrationReportRequestedEvent.class);
    } catch (JacksonException exception) {
      throw new IllegalArgumentException("Registration report request is invalid.", exception);
    }
    validate(event);
    var existingInbox = inboxRepository.findById(event.eventId());
    if (existingInbox.isPresent() && existingInbox.get().getProcessedAt() != null) return;
    DocumentsReportingIntegrationInbox inbox =
        existingInbox.orElseGet(
            () ->
                inboxRepository.save(
                    new DocumentsReportingIntegrationInbox(
                        event.eventId(),
                        EmhareMessagingTopology.REGISTRATION_REPORT_REQUESTED_EVENT,
                        "student-records-service",
                        payload,
                        clock.instant())));
    GeneratedDocument document =
        documentRepository
            .findBySourceRegistrationReportRequestIdAndDeletedAtIsNull(event.reportRequestId())
            .orElseGet(
                () -> documentRepository.save(new GeneratedDocument(event, clock.instant())));
    if (document.getStatus() == GeneratedDocument.Status.STORED) {
      outboxService.enqueueRegistrationReportStored(document, true, null);
    }
    inbox.markProcessed(clock.instant());
  }

  private void validate(RegistrationReportRequestedEvent event) {
    if (event == null
        || event.eventId() == null
        || event.schemaVersion() != RegistrationReportRequestedEvent.CURRENT_SCHEMA_VERSION
        || event.occurredAt() == null
        || event.reportRequestId() == null
        || event.reportType() == null
        || event.reportType().isBlank()
        || event.outputFormat() == null
        || event.outputFormat().isBlank()
        || event.scopeJson() == null
        || event.columns() == null
        || event.columns().isEmpty()
        || event.columns().size() > MAXIMUM_COLUMNS
        || event.rows() == null
        || event.rows().size() > MAXIMUM_ROWS
        || event.requestedByUserId() == null
        || event.requestedAt() == null) {
      throw new IllegalArgumentException("Registration report request is invalid or unsupported.");
    }
    try {
      if (!objectMapper.readTree(event.scopeJson()).isObject()) {
        throw new IllegalArgumentException("Registration report scope must be a JSON object.");
      }
    } catch (JacksonException exception) {
      throw new IllegalArgumentException("Registration report scope is invalid JSON.", exception);
    }
  }
}
