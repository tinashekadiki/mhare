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
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.core.Message;
import tools.jackson.databind.ObjectMapper;
import zw.ac.uz.emhare.common.messaging.StudentFinancialClearanceEvaluatedEvent;
import zw.ac.uz.emhare.studentrecords.registration.eligibility.RegistrationEligibilityProjectionService;
import zw.ac.uz.emhare.studentrecords.registration.eligibility.api.model.RegistrationEligibilityProjectionRequests.FinancialClearanceProjection;

/** Finance-owned clearance projection contract and idempotency. @author Tinashe K */
class StudentFinancialClearanceEvaluatedEventListenerTest {
  private static final Instant NOW = Instant.parse("2026-09-02T08:00:00Z");

  @Test
  void projectsAClaimedUsdClearanceExactlyOnce() throws Exception {
    StudentRecordsIntegrationInbox inbox = mock(StudentRecordsIntegrationInbox.class);
    RegistrationEligibilityProjectionService projections =
        mock(RegistrationEligibilityProjectionService.class);
    ObjectMapper mapper = new ObjectMapper();
    StudentFinancialClearanceEvaluatedEvent event = event(1, "USD", "CLEAR");
    when(inbox.claim(any(), any(), any(), any(), any())).thenReturn(true, false);
    StudentFinancialClearanceEvaluatedEventListener listener =
        new StudentFinancialClearanceEvaluatedEventListener(
            inbox, projections, mapper, Clock.fixed(NOW, ZoneOffset.UTC));
    Message message = new Message(mapper.writeValueAsBytes(event));

    listener.handle(message);
    listener.handle(message);

    ArgumentCaptor<FinancialClearanceProjection> captured =
        ArgumentCaptor.forClass(FinancialClearanceProjection.class);
    verify(projections)
        .project(captured.capture(), org.mockito.ArgumentMatchers.eq(event.requestEventId()));
    assertThat(captured.getValue().sourceClearanceId()).isEqualTo(event.clearanceEvaluationId());
    assertThat(captured.getValue().cleared()).isTrue();
    verify(inbox).markProcessed(event.eventId(), NOW);
  }

  @Test
  void rejectsUnsupportedCurrencyAndSchemaBeforeProjection() throws Exception {
    RegistrationEligibilityProjectionService projections =
        mock(RegistrationEligibilityProjectionService.class);
    ObjectMapper mapper = new ObjectMapper();
    StudentFinancialClearanceEvaluatedEventListener listener =
        new StudentFinancialClearanceEvaluatedEventListener(
            mock(StudentRecordsIntegrationInbox.class),
            projections,
            mapper,
            Clock.fixed(NOW, ZoneOffset.UTC));

    assertThatThrownBy(
            () -> listener.handle(new Message(mapper.writeValueAsBytes(event(1, "ZWG", "CLEAR")))))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(
            () -> listener.handle(new Message(mapper.writeValueAsBytes(event(99, "USD", "CLEAR")))))
        .isInstanceOf(IllegalArgumentException.class);
    verify(projections, never()).project(any(FinancialClearanceProjection.class));
  }

  @Test
  void validatesEveryRequiredFinanceFactBeforeInboxClaiming() throws Exception {
    StudentRecordsIntegrationInbox inbox = mock(StudentRecordsIntegrationInbox.class);
    RegistrationEligibilityProjectionService projections =
        mock(RegistrationEligibilityProjectionService.class);
    ObjectMapper mapper = new ObjectMapper();
    StudentFinancialClearanceEvaluatedEventListener listener =
        new StudentFinancialClearanceEvaluatedEventListener(
            inbox, projections, mapper, Clock.fixed(NOW, ZoneOffset.UTC));
    Map<String, Object> valid = mapper.convertValue(event(1, "USD", "CLEAR"), Map.class);

    for (Map.Entry<String, Object> invalid :
        Map.<String, Object>ofEntries(
                Map.entry("eventId", "NULL"),
                Map.entry("occurredAt", "NULL"),
                Map.entry("clearanceEvaluationId", "NULL"),
                Map.entry("sourceVersion", -1),
                Map.entry("requestEventId", "NULL"),
                Map.entry("registrationSessionId", "NULL"),
                Map.entry("studentId", "NULL"),
                Map.entry("programmeEnrolmentId", "NULL"),
                Map.entry("academicPeriodId", "NULL"),
                Map.entry("studentFinanceAccountId", "NULL"),
                Map.entry("outstandingBaseAmount", "NULL"),
                Map.entry("clearanceCode", " "),
                Map.entry("reason", " "),
                Map.entry("evaluatedAt", "NULL"))
            .entrySet()) {
      Map<String, Object> payload = new LinkedHashMap<>(valid);
      payload.put(invalid.getKey(), "NULL".equals(invalid.getValue()) ? null : invalid.getValue());
      assertThatThrownBy(() -> listener.handle(new Message(mapper.writeValueAsBytes(payload))))
          .isInstanceOf(IllegalArgumentException.class);
    }
    assertThatThrownBy(() -> listener.handle(new Message("bad-json".getBytes())))
        .isInstanceOf(IllegalArgumentException.class);
    verify(inbox, never()).claim(any(), any(), any(), any(), any());
    verify(projections, never()).project(any(FinancialClearanceProjection.class));
  }

  private StudentFinancialClearanceEvaluatedEvent event(
      int schemaVersion, String baseCurrency, String code) {
    return new StudentFinancialClearanceEvaluatedEvent(
        UUID.randomUUID(),
        schemaVersion,
        NOW,
        UUID.randomUUID(),
        1,
        UUID.randomUUID(),
        UUID.randomUUID(),
        UUID.randomUUID(),
        UUID.randomUUID(),
        UUID.randomUUID(),
        UUID.randomUUID(),
        UUID.randomUUID(),
        baseCurrency,
        new BigDecimal("25.00"),
        true,
        code,
        "Account is within the approved threshold.",
        NOW);
  }
}
