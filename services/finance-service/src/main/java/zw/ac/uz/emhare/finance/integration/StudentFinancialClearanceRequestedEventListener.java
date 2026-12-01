package zw.ac.uz.emhare.finance.integration;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;
import zw.ac.uz.emhare.common.messaging.EmhareMessagingTopology;
import zw.ac.uz.emhare.common.messaging.StudentFinancialClearanceRequestedEvent;
import zw.ac.uz.emhare.finance.clearance.StudentFinancialClearanceService;

/** Evaluates Student Records clearance requests exactly once. @author Tinashe K */
@Component
public class StudentFinancialClearanceRequestedEventListener {
  private final FinanceIntegrationInbox inbox;
  private final StudentFinancialClearanceService clearanceService;
  private final ObjectMapper objectMapper;
  private final Clock clock;

  public StudentFinancialClearanceRequestedEventListener(
      FinanceIntegrationInbox inbox,
      StudentFinancialClearanceService clearanceService,
      ObjectMapper objectMapper,
      Clock clock) {
    this.inbox = inbox;
    this.clearanceService = clearanceService;
    this.objectMapper = objectMapper;
    this.clock = clock;
  }

  @Transactional
  @RabbitListener(
      queues = EmhareMessagingTopology.STUDENT_FINANCIAL_CLEARANCE_REQUESTED_FINANCE_QUEUE)
  public void handle(Message message) {
    String payload = new String(message.getBody(), StandardCharsets.UTF_8);
    StudentFinancialClearanceRequestedEvent event = deserialize(payload);
    validate(event);
    if (!inbox.claim(
        event.eventId(),
        EmhareMessagingTopology.STUDENT_FINANCIAL_CLEARANCE_REQUESTED_EVENT,
        "student-records-service",
        payload,
        clock.instant())) return;
    clearanceService.evaluate(event);
    inbox.markProcessed(event.eventId(), clock.instant());
  }

  private StudentFinancialClearanceRequestedEvent deserialize(String payload) {
    try {
      return objectMapper.readValue(payload, StudentFinancialClearanceRequestedEvent.class);
    } catch (JacksonException exception) {
      throw new IllegalArgumentException("Financial-clearance request is invalid.", exception);
    }
  }

  private void validate(StudentFinancialClearanceRequestedEvent event) {
    if (event == null
        || event.eventId() == null
        || event.schemaVersion() != StudentFinancialClearanceRequestedEvent.CURRENT_SCHEMA_VERSION
        || event.occurredAt() == null
        || event.registrationSessionId() == null
        || event.studentId() == null
        || event.studentNumber() == null
        || event.studentNumber().isBlank()
        || event.programmeEnrolmentId() == null
        || event.academicPeriodId() == null) {
      throw new IllegalArgumentException(
          "Financial-clearance request is incomplete or uses an unsupported schema version.");
    }
  }
}
