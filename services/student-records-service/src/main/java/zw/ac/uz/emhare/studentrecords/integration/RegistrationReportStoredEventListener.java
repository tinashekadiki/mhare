package zw.ac.uz.emhare.studentrecords.integration;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;
import zw.ac.uz.emhare.common.messaging.EmhareMessagingTopology;
import zw.ac.uz.emhare.common.messaging.RegistrationReportStoredEvent;
import zw.ac.uz.emhare.studentrecords.reporting.registration.RegistrationReportingService;

/** Completes report requests from Documents and Reporting facts. @author Tinashe K */
@Component
public class RegistrationReportStoredEventListener {
  private final StudentRecordsIntegrationInbox inbox;
  private final RegistrationReportingService reports;
  private final ObjectMapper objectMapper;
  private final Clock clock;

  public RegistrationReportStoredEventListener(
      StudentRecordsIntegrationInbox inbox,
      RegistrationReportingService reports,
      ObjectMapper objectMapper,
      Clock clock) {
    this.inbox = inbox;
    this.reports = reports;
    this.objectMapper = objectMapper;
    this.clock = clock;
  }

  @Transactional
  @RabbitListener(queues = EmhareMessagingTopology.REGISTRATION_REPORT_STORED_STUDENT_RECORDS_QUEUE)
  public void handle(Message message) {
    String payload = new String(message.getBody(), StandardCharsets.UTF_8);
    RegistrationReportStoredEvent event = deserialize(payload);
    validate(event);
    if (!inbox.claim(
        event.eventId(),
        EmhareMessagingTopology.REGISTRATION_REPORT_STORED_EVENT,
        "documents-reporting-service",
        payload,
        clock.instant())) return;
    reports.complete(
        event.reportRequestId(),
        event.generatedDocumentId(),
        event.stored(),
        event.failureReason());
    inbox.markProcessed(event.eventId(), clock.instant());
  }

  private RegistrationReportStoredEvent deserialize(String payload) {
    try {
      return objectMapper.readValue(payload, RegistrationReportStoredEvent.class);
    } catch (JacksonException exception) {
      throw new IllegalArgumentException("Registration-report result is invalid.", exception);
    }
  }

  private void validate(RegistrationReportStoredEvent event) {
    if (event == null
        || event.eventId() == null
        || event.schemaVersion() != RegistrationReportStoredEvent.CURRENT_SCHEMA_VERSION
        || event.occurredAt() == null
        || event.reportRequestId() == null
        || event.generatedDocumentId() == null
        || (!event.stored()
            && (event.failureReason() == null || event.failureReason().isBlank()))) {
      throw new IllegalArgumentException(
          "Registration-report result is incomplete or uses an unsupported schema version.");
    }
  }
}
