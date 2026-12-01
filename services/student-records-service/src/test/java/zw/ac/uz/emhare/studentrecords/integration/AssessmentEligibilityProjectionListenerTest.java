package zw.ac.uz.emhare.studentrecords.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.core.Message;
import tools.jackson.databind.ObjectMapper;
import zw.ac.uz.emhare.common.messaging.ProgressionDecisionPublishedEvent;
import zw.ac.uz.emhare.common.messaging.PublishedResultVersionCreatedEvent;
import zw.ac.uz.emhare.studentrecords.registration.eligibility.RegistrationEligibilityProjectionService;
import zw.ac.uz.emhare.studentrecords.registration.eligibility.api.model.RegistrationEligibilityProjectionRequests.ModuleResultProjection;
import zw.ac.uz.emhare.studentrecords.registration.eligibility.api.model.RegistrationEligibilityProjectionRequests.ProgressionProjection;

/** Assessment result and progression projection contracts. @author Tinashe K */
class AssessmentEligibilityProjectionListenerTest {
  private static final Instant NOW = Instant.parse("2026-09-02T08:00:00Z");

  @Test
  void projectsPublishedResultsAndSupersessionEvidenceExactlyOnce() throws Exception {
    StudentRecordsIntegrationInbox inbox = mock(StudentRecordsIntegrationInbox.class);
    RegistrationEligibilityProjectionService projections =
        mock(RegistrationEligibilityProjectionService.class);
    ObjectMapper mapper = new ObjectMapper();
    PublishedResultVersionCreatedEvent event = resultEvent(1, 2);
    when(inbox.claim(any(), any(), any(), any(), any())).thenReturn(true, false);
    AssessmentEligibilityProjectionListener listener = listener(inbox, projections, mapper);
    Message message = new Message(mapper.writeValueAsBytes(event));

    listener.onPublishedResult(message);
    listener.onPublishedResult(message);

    verify(projections)
        .supersedeResult(event.supersedesPublishedResultId(), event.publishedResultId(), NOW);
    ArgumentCaptor<ModuleResultProjection> captured =
        ArgumentCaptor.forClass(ModuleResultProjection.class);
    verify(projections).project(captured.capture());
    assertThat(captured.getValue().sourceVersion()).isEqualTo(2);
    assertThat(captured.getValue().passed()).isTrue();
    verify(inbox).markProcessed(event.eventId(), NOW);
  }

  @Test
  void projectsTheAllowedNextStageFromAProgressionDecision() throws Exception {
    StudentRecordsIntegrationInbox inbox = mock(StudentRecordsIntegrationInbox.class);
    RegistrationEligibilityProjectionService projections =
        mock(RegistrationEligibilityProjectionService.class);
    ObjectMapper mapper = new ObjectMapper();
    ProgressionDecisionPublishedEvent event = progressionEvent(1, "PROCEED", 3);
    when(inbox.claim(any(), any(), any(), any(), any())).thenReturn(true);
    AssessmentEligibilityProjectionListener listener = listener(inbox, projections, mapper);

    listener.onProgressionDecision(new Message(mapper.writeValueAsBytes(event)));

    ArgumentCaptor<ProgressionProjection> captured =
        ArgumentCaptor.forClass(ProgressionProjection.class);
    verify(projections).project(captured.capture());
    assertThat(captured.getValue().allowedStage()).isEqualTo(3);
    assertThat(captured.getValue().progressionAllowed()).isTrue();
  }

  @Test
  void rejectsUnsupportedAssessmentContractsBeforeProjection() throws Exception {
    RegistrationEligibilityProjectionService projections =
        mock(RegistrationEligibilityProjectionService.class);
    ObjectMapper mapper = new ObjectMapper();
    AssessmentEligibilityProjectionListener listener =
        listener(mock(StudentRecordsIntegrationInbox.class), projections, mapper);

    assertThatThrownBy(
            () ->
                listener.onPublishedResult(
                    new Message(mapper.writeValueAsBytes(resultEvent(99, 1)))))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(
            () ->
                listener.onProgressionDecision(
                    new Message(mapper.writeValueAsBytes(progressionEvent(1, " ", 3)))))
        .isInstanceOf(IllegalArgumentException.class);
    verify(projections, never()).project(any(ModuleResultProjection.class));
    verify(projections, never()).project(any(ProgressionProjection.class));
  }

  @Test
  void validatesEveryRequiredResultAndProgressionFieldBeforeClaiming() throws Exception {
    StudentRecordsIntegrationInbox inbox = mock(StudentRecordsIntegrationInbox.class);
    RegistrationEligibilityProjectionService projections =
        mock(RegistrationEligibilityProjectionService.class);
    ObjectMapper mapper = new ObjectMapper();
    AssessmentEligibilityProjectionListener listener = listener(inbox, projections, mapper);

    Map<String, Object> validResult = mapper.convertValue(resultEvent(1, 1), Map.class);
    for (Map.Entry<String, Object> invalid :
        Map.<String, Object>ofEntries(
                Map.entry("eventId", "NULL"),
                Map.entry("occurredAt", "NULL"),
                Map.entry("publishedResultId", "NULL"),
                Map.entry("studentId", "NULL"),
                Map.entry("programmeEnrolmentId", "NULL"),
                Map.entry("moduleId", "NULL"),
                Map.entry("moduleCode", " "),
                Map.entry("finalMark", "NULL"),
                Map.entry("publicationVersion", 0),
                Map.entry("publishedAt", "NULL"))
            .entrySet()) {
      Map<String, Object> payload = new LinkedHashMap<>(validResult);
      payload.put(invalid.getKey(), "NULL".equals(invalid.getValue()) ? null : invalid.getValue());
      assertThatThrownBy(
              () -> listener.onPublishedResult(new Message(mapper.writeValueAsBytes(payload))))
          .isInstanceOf(IllegalArgumentException.class);
    }

    Map<String, Object> validProgression =
        mapper.convertValue(progressionEvent(1, "PROCEED", 3), Map.class);
    for (Map.Entry<String, Object> invalid :
        Map.<String, Object>ofEntries(
                Map.entry("eventId", "NULL"),
                Map.entry("occurredAt", "NULL"),
                Map.entry("progressionDecisionId", "NULL"),
                Map.entry("decisionVersion", 0),
                Map.entry("studentId", "NULL"),
                Map.entry("programmeEnrolmentId", "NULL"),
                Map.entry("programmePeriodNumber", 0),
                Map.entry("nextProgrammePeriodNumber", 0),
                Map.entry("decisionCode", "NULL"),
                Map.entry("publishedAt", "NULL"))
            .entrySet()) {
      Map<String, Object> payload = new LinkedHashMap<>(validProgression);
      payload.put(invalid.getKey(), "NULL".equals(invalid.getValue()) ? null : invalid.getValue());
      assertThatThrownBy(
              () -> listener.onProgressionDecision(new Message(mapper.writeValueAsBytes(payload))))
          .isInstanceOf(IllegalArgumentException.class);
    }
    assertThatThrownBy(() -> listener.onPublishedResult(new Message("bad-json".getBytes())))
        .isInstanceOf(IllegalArgumentException.class);
    verify(inbox, never()).claim(any(), any(), any(), any(), any());
  }

  @Test
  void excludedDecisionWithoutNextStageKeepsCurrentStageAndBlocksProgression() throws Exception {
    StudentRecordsIntegrationInbox inbox = mock(StudentRecordsIntegrationInbox.class);
    RegistrationEligibilityProjectionService projections =
        mock(RegistrationEligibilityProjectionService.class);
    ObjectMapper mapper = new ObjectMapper();
    ProgressionDecisionPublishedEvent event = progressionEvent(1, "EXCLUDE", null);
    when(inbox.claim(any(), any(), any(), any(), any())).thenReturn(true);

    listener(inbox, projections, mapper)
        .onProgressionDecision(new Message(mapper.writeValueAsBytes(event)));

    ArgumentCaptor<ProgressionProjection> captured =
        ArgumentCaptor.forClass(ProgressionProjection.class);
    verify(projections).project(captured.capture());
    assertThat(captured.getValue().allowedStage()).isEqualTo(2);
    assertThat(captured.getValue().progressionAllowed()).isFalse();
  }

  private AssessmentEligibilityProjectionListener listener(
      StudentRecordsIntegrationInbox inbox,
      RegistrationEligibilityProjectionService projections,
      ObjectMapper mapper) {
    return new AssessmentEligibilityProjectionListener(
        inbox, projections, mapper, Clock.fixed(NOW, ZoneOffset.UTC));
  }

  private PublishedResultVersionCreatedEvent resultEvent(int schemaVersion, int version) {
    return new PublishedResultVersionCreatedEvent(
        UUID.randomUUID(),
        schemaVersion,
        NOW,
        UUID.randomUUID(),
        UUID.randomUUID(),
        UUID.randomUUID(),
        UUID.randomUUID(),
        "R260001A",
        UUID.randomUUID(),
        UUID.randomUUID(),
        UUID.randomUUID(),
        UUID.randomUUID(),
        "2026-S1",
        UUID.randomUUID(),
        "CSC101",
        "Programming I",
        "COMPULSORY",
        new BigDecimal("12.00"),
        new BigDecimal("68.00"),
        "2.1",
        "PASS",
        true,
        version,
        UUID.randomUUID(),
        null,
        UUID.randomUUID(),
        NOW);
  }

  private ProgressionDecisionPublishedEvent progressionEvent(
      int schemaVersion, String decisionCode, Integer nextStage) {
    return new ProgressionDecisionPublishedEvent(
        UUID.randomUUID(),
        schemaVersion,
        NOW,
        UUID.randomUUID(),
        "PRG-2026-0001",
        1,
        null,
        UUID.randomUUID(),
        "UG-PROGRESSION",
        1,
        UUID.randomUUID(),
        UUID.randomUUID(),
        "R260001A",
        UUID.randomUUID(),
        UUID.randomUUID(),
        UUID.randomUUID(),
        UUID.randomUUID(),
        "2026-S1",
        2,
        decisionCode,
        "Proceed",
        nextStage,
        new BigDecimal("120.00"),
        new BigDecimal("108.00"),
        new BigDecimal("12.00"),
        1,
        0,
        new BigDecimal("64.00"),
        UUID.randomUUID(),
        NOW,
        List.of(UUID.randomUUID()));
  }
}
