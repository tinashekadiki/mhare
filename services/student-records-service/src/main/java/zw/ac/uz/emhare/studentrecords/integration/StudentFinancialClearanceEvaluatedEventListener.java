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
import zw.ac.uz.emhare.common.messaging.StudentFinancialClearanceEvaluatedEvent;
import zw.ac.uz.emhare.studentrecords.registration.eligibility.RegistrationEligibilityProjectionService;
import zw.ac.uz.emhare.studentrecords.registration.eligibility.api.model.RegistrationEligibilityProjectionRequests.FinancialClearanceProjection;

/** Projects Finance-owned registration clearance exactly once. @author Tinashe K */
@Component
public class StudentFinancialClearanceEvaluatedEventListener {
  private final StudentRecordsIntegrationInbox inbox;
  private final RegistrationEligibilityProjectionService projections;
  private final ObjectMapper objectMapper;
  private final Clock clock;

  public StudentFinancialClearanceEvaluatedEventListener(
      StudentRecordsIntegrationInbox inbox,
      RegistrationEligibilityProjectionService projections,
      ObjectMapper objectMapper,
      Clock clock) {
    this.inbox = inbox;
    this.projections = projections;
    this.objectMapper = objectMapper;
    this.clock = clock;
  }

  @Transactional
  @RabbitListener(
      queues = EmhareMessagingTopology.STUDENT_FINANCIAL_CLEARANCE_EVALUATED_STUDENT_RECORDS_QUEUE)
  public void handle(Message message) {
    String payload = new String(message.getBody(), StandardCharsets.UTF_8);
    StudentFinancialClearanceEvaluatedEvent event = deserialize(payload);
    validate(event);
    if (!inbox.claim(
        event.eventId(),
        EmhareMessagingTopology.STUDENT_FINANCIAL_CLEARANCE_EVALUATED_EVENT,
        "finance-service",
        payload,
        clock.instant())) return;
    projections.project(
        new FinancialClearanceProjection(
            event.studentId(),
            event.programmeEnrolmentId(),
            event.academicPeriodId(),
            event.cleared(),
            event.clearanceCode(),
            event.reason(),
            event.clearanceEvaluationId(),
            event.sourceVersion(),
            event.evaluatedAt()),
        event.requestEventId());
    inbox.markProcessed(event.eventId(), clock.instant());
  }

  private StudentFinancialClearanceEvaluatedEvent deserialize(String payload) {
    try {
      return objectMapper.readValue(payload, StudentFinancialClearanceEvaluatedEvent.class);
    } catch (JacksonException exception) {
      throw new IllegalArgumentException("Financial-clearance event is invalid.", exception);
    }
  }

  private void validate(StudentFinancialClearanceEvaluatedEvent event) {
    if (event == null
        || event.eventId() == null
        || event.schemaVersion() != StudentFinancialClearanceEvaluatedEvent.CURRENT_SCHEMA_VERSION
        || event.occurredAt() == null
        || event.clearanceEvaluationId() == null
        || event.sourceVersion() < 0
        || event.requestEventId() == null
        || event.registrationSessionId() == null
        || event.studentId() == null
        || event.programmeEnrolmentId() == null
        || event.academicPeriodId() == null
        || event.studentFinanceAccountId() == null
        || !"USD".equals(event.baseCurrencyCode())
        || event.outstandingBaseAmount() == null
        || event.clearanceCode() == null
        || event.clearanceCode().isBlank()
        || event.reason() == null
        || event.reason().isBlank()
        || event.evaluatedAt() == null) {
      throw new IllegalArgumentException(
          "Financial-clearance event is incomplete or uses an unsupported schema version.");
    }
  }
}
