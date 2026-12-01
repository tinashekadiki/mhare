package zw.ac.uz.emhare.finance.integration;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import tools.jackson.databind.ObjectMapper;
import zw.ac.uz.emhare.common.messaging.EmhareMessagingTopology;
import zw.ac.uz.emhare.common.messaging.StudentFinancialClearanceRequestedEvent;
import zw.ac.uz.emhare.finance.clearance.StudentFinancialClearanceService;

/** Finance clearance request contract and inbox idempotency. @author Tinashe K */
class StudentFinancialClearanceRequestedEventListenerTest {
  private static final Instant NOW = Instant.parse("2026-09-02T08:00:00Z");

  @Test
  void evaluatesAClaimedRequestExactlyOnce() throws Exception {
    FinanceIntegrationInbox inbox = mock(FinanceIntegrationInbox.class);
    StudentFinancialClearanceService clearances = mock(StudentFinancialClearanceService.class);
    ObjectMapper mapper = new ObjectMapper();
    StudentFinancialClearanceRequestedEvent event = event(1, "R260001A");
    when(inbox.claim(
            event.eventId(),
            EmhareMessagingTopology.STUDENT_FINANCIAL_CLEARANCE_REQUESTED_EVENT,
            "student-records-service",
            mapper.writeValueAsString(event),
            NOW))
        .thenReturn(true, false);
    StudentFinancialClearanceRequestedEventListener listener =
        new StudentFinancialClearanceRequestedEventListener(
            inbox, clearances, mapper, Clock.fixed(NOW, ZoneOffset.UTC));
    Message message = new Message(mapper.writeValueAsBytes(event));

    listener.handle(message);
    listener.handle(message);

    verify(clearances).evaluate(event);
    verify(inbox).markProcessed(event.eventId(), NOW);
  }

  @Test
  void rejectsUnsupportedOrIncompleteRequestsBeforeClaimingThem() throws Exception {
    FinanceIntegrationInbox inbox = mock(FinanceIntegrationInbox.class);
    ObjectMapper mapper = new ObjectMapper();
    StudentFinancialClearanceRequestedEventListener listener =
        new StudentFinancialClearanceRequestedEventListener(
            inbox,
            mock(StudentFinancialClearanceService.class),
            mapper,
            Clock.fixed(NOW, ZoneOffset.UTC));

    assertThatThrownBy(
            () -> listener.handle(new Message(mapper.writeValueAsBytes(event(99, "R260001A")))))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> listener.handle(new Message(mapper.writeValueAsBytes(event(1, " ")))))
        .isInstanceOf(IllegalArgumentException.class);
    verify(inbox, never())
        .claim(
            org.mockito.ArgumentMatchers.any(),
            org.mockito.ArgumentMatchers.any(),
            org.mockito.ArgumentMatchers.any(),
            org.mockito.ArgumentMatchers.any(),
            org.mockito.ArgumentMatchers.any());
  }

  @Test
  void validatesEveryRequiredRequestFieldAndMalformedJson() throws Exception {
    FinanceIntegrationInbox inbox = mock(FinanceIntegrationInbox.class);
    StudentFinancialClearanceService clearances = mock(StudentFinancialClearanceService.class);
    ObjectMapper mapper = new ObjectMapper();
    StudentFinancialClearanceRequestedEventListener listener =
        new StudentFinancialClearanceRequestedEventListener(
            inbox, clearances, mapper, Clock.fixed(NOW, ZoneOffset.UTC));
    Map<String, Object> valid = mapper.convertValue(event(1, "R260001A"), Map.class);
    for (String field :
        java.util.List.of(
            "eventId",
            "occurredAt",
            "registrationSessionId",
            "studentId",
            "programmeEnrolmentId",
            "academicPeriodId")) {
      Map<String, Object> payload = new LinkedHashMap<>(valid);
      payload.put(field, null);
      assertThatThrownBy(() -> listener.handle(new Message(mapper.writeValueAsBytes(payload))))
          .isInstanceOf(IllegalArgumentException.class);
    }
    assertThatThrownBy(() -> listener.handle(new Message("bad-json".getBytes())))
        .isInstanceOf(IllegalArgumentException.class);
    verify(inbox, never())
        .claim(
            org.mockito.ArgumentMatchers.any(),
            org.mockito.ArgumentMatchers.any(),
            org.mockito.ArgumentMatchers.any(),
            org.mockito.ArgumentMatchers.any(),
            org.mockito.ArgumentMatchers.any());
    verify(clearances, never()).evaluate(org.mockito.ArgumentMatchers.any());
  }

  private StudentFinancialClearanceRequestedEvent event(int schemaVersion, String studentNumber) {
    return new StudentFinancialClearanceRequestedEvent(
        UUID.randomUUID(),
        schemaVersion,
        NOW,
        UUID.randomUUID(),
        UUID.randomUUID(),
        studentNumber,
        UUID.randomUUID(),
        UUID.randomUUID());
  }
}
