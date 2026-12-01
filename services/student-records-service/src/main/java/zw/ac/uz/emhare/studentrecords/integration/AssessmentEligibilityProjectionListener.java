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
import zw.ac.uz.emhare.common.messaging.ProgressionDecisionPublishedEvent;
import zw.ac.uz.emhare.common.messaging.PublishedResultVersionCreatedEvent;
import zw.ac.uz.emhare.studentrecords.registration.eligibility.RegistrationEligibilityProjectionService;
import zw.ac.uz.emhare.studentrecords.registration.eligibility.api.model.RegistrationEligibilityProjectionRequests.ModuleResultProjection;
import zw.ac.uz.emhare.studentrecords.registration.eligibility.api.model.RegistrationEligibilityProjectionRequests.ProgressionProjection;

/** Projects authoritative Assessment facts into registration eligibility. @author Tinashe K */
@Component
public class AssessmentEligibilityProjectionListener {
  private final StudentRecordsIntegrationInbox inbox;
  private final RegistrationEligibilityProjectionService projections;
  private final ObjectMapper objectMapper;
  private final Clock clock;

  public AssessmentEligibilityProjectionListener(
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
      queues = EmhareMessagingTopology.PUBLISHED_RESULT_VERSION_CREATED_STUDENT_RECORDS_QUEUE)
  public void onPublishedResult(Message message) {
    String payload = new String(message.getBody(), StandardCharsets.UTF_8);
    PublishedResultVersionCreatedEvent event =
        deserialize(payload, PublishedResultVersionCreatedEvent.class);
    validate(event);
    if (!inbox.claim(
        event.eventId(),
        EmhareMessagingTopology.PUBLISHED_RESULT_VERSION_CREATED_EVENT,
        "assessment-results-service",
        payload,
        clock.instant())) return;
    projections.supersedeResult(
        event.supersedesPublishedResultId(), event.publishedResultId(), event.publishedAt());
    projections.project(
        new ModuleResultProjection(
            event.studentId(),
            event.moduleId(),
            null,
            event.moduleCode(),
            event.finalMark(),
            event.passing(),
            event.publishedResultId(),
            event.publicationVersion(),
            event.publishedAt()));
    inbox.markProcessed(event.eventId(), clock.instant());
  }

  @Transactional
  @RabbitListener(
      queues = EmhareMessagingTopology.PROGRESSION_DECISION_PUBLISHED_STUDENT_RECORDS_QUEUE)
  public void onProgressionDecision(Message message) {
    String payload = new String(message.getBody(), StandardCharsets.UTF_8);
    ProgressionDecisionPublishedEvent event =
        deserialize(payload, ProgressionDecisionPublishedEvent.class);
    validate(event);
    if (!inbox.claim(
        event.eventId(),
        EmhareMessagingTopology.PROGRESSION_DECISION_PUBLISHED_EVENT,
        "assessment-results-service",
        payload,
        clock.instant())) return;
    int allowedStage =
        event.nextProgrammePeriodNumber() == null
            ? event.programmePeriodNumber()
            : event.nextProgrammePeriodNumber();
    projections.project(
        new ProgressionProjection(
            event.studentId(),
            event.programmeEnrolmentId(),
            event.programmePeriodNumber(),
            allowedStage,
            event.decisionCode(),
            !"EXCLUDE".equals(event.decisionCode()),
            event.progressionDecisionId(),
            event.decisionVersion(),
            event.publishedAt()));
    inbox.markProcessed(event.eventId(), clock.instant());
  }

  private void validate(PublishedResultVersionCreatedEvent event) {
    if (event == null
        || event.eventId() == null
        || event.schemaVersion() != PublishedResultVersionCreatedEvent.CURRENT_SCHEMA_VERSION
        || event.occurredAt() == null
        || event.publishedResultId() == null
        || event.studentId() == null
        || event.programmeEnrolmentId() == null
        || event.moduleId() == null
        || event.moduleCode() == null
        || event.moduleCode().isBlank()
        || event.finalMark() == null
        || event.publicationVersion() < 1
        || event.publishedAt() == null) {
      throw new IllegalArgumentException(
          "Published result is incomplete or uses an unsupported schema version.");
    }
  }

  private void validate(ProgressionDecisionPublishedEvent event) {
    if (event == null
        || event.eventId() == null
        || event.schemaVersion() != ProgressionDecisionPublishedEvent.CURRENT_SCHEMA_VERSION
        || event.occurredAt() == null
        || event.progressionDecisionId() == null
        || event.decisionVersion() < 1
        || event.studentId() == null
        || event.programmeEnrolmentId() == null
        || event.programmePeriodNumber() < 1
        || (event.nextProgrammePeriodNumber() != null && event.nextProgrammePeriodNumber() < 1)
        || event.decisionCode() == null
        || event.decisionCode().isBlank()
        || event.publishedAt() == null) {
      throw new IllegalArgumentException(
          "Progression decision is incomplete or uses an unsupported schema version.");
    }
  }

  private <T> T deserialize(String payload, Class<T> eventType) {
    try {
      return objectMapper.readValue(payload, eventType);
    } catch (JacksonException exception) {
      throw new IllegalArgumentException("Assessment eligibility event is invalid.", exception);
    }
  }
}
