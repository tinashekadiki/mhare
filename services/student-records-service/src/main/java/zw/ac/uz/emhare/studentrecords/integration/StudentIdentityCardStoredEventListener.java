package zw.ac.uz.emhare.studentrecords.integration;

import java.nio.charset.StandardCharsets;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;
import zw.ac.uz.emhare.common.messaging.EmhareMessagingTopology;
import zw.ac.uz.emhare.common.messaging.StudentIdentityCardStoredEvent;
import zw.ac.uz.emhare.studentrecords.identitycard.StudentIdentityCardService;

/**
 * Applies idempotent official-card storage results from Documents and Reporting. @author Tinashe K
 */
@Component
public class StudentIdentityCardStoredEventListener {
  private final StudentRecordsIntegrationInbox inbox;
  private final StudentIdentityCardService cardService;
  private final ObjectMapper objectMapper;

  public StudentIdentityCardStoredEventListener(
      StudentRecordsIntegrationInbox inbox,
      StudentIdentityCardService cardService,
      ObjectMapper objectMapper) {
    this.inbox = inbox;
    this.cardService = cardService;
    this.objectMapper = objectMapper;
  }

  @RabbitListener(
      queues = EmhareMessagingTopology.STUDENT_IDENTITY_CARD_STORED_STUDENT_RECORDS_QUEUE)
  @Transactional
  public void receive(Message message) {
    String payload = new String(message.getBody(), StandardCharsets.UTF_8);
    StudentIdentityCardStoredEvent event;
    try {
      event = objectMapper.readValue(payload, StudentIdentityCardStoredEvent.class);
    } catch (JacksonException exception) {
      throw new IllegalArgumentException(
          "Student identity-card storage event is invalid.", exception);
    }
    if (event.schemaVersion() != StudentIdentityCardStoredEvent.CURRENT_SCHEMA_VERSION
        || event.eventId() == null
        || event.identityCardId() == null
        || event.generatedDocumentId() == null
        || event.storedAt() == null) {
      throw new IllegalArgumentException(
          "Student identity-card storage event is invalid or unsupported.");
    }
    if (!inbox.claim(
        event.eventId(),
        EmhareMessagingTopology.STUDENT_IDENTITY_CARD_STORED_EVENT,
        "documents-reporting-service",
        payload,
        event.occurredAt())) {
      return;
    }
    cardService.markStored(
        event.identityCardId(), event.cardVersion(), event.generatedDocumentId(), event.storedAt());
    inbox.markProcessed(event.eventId(), event.occurredAt());
  }
}
