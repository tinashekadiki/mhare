package zw.ac.uz.emhare.studentrecords.integration;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import tools.jackson.databind.ObjectMapper;
import zw.ac.uz.emhare.common.messaging.RegistrationReportStoredEvent;
import zw.ac.uz.emhare.studentrecords.reporting.registration.RegistrationReportingService;

/** Documents-owned report completion contract and inbox idempotency. @author Tinashe K */
class RegistrationReportStoredEventListenerTest {
  private static final Instant NOW = Instant.parse("2026-09-02T08:00:00Z");

  @Test
  void completesAClaimedReportExactlyOnce() throws Exception {
    StudentRecordsIntegrationInbox inbox = mock(StudentRecordsIntegrationInbox.class);
    RegistrationReportingService reports = mock(RegistrationReportingService.class);
    ObjectMapper mapper = new ObjectMapper();
    RegistrationReportStoredEvent event = event(1, true, null);
    when(inbox.claim(any(), any(), any(), any(), any())).thenReturn(true, false);
    RegistrationReportStoredEventListener listener =
        new RegistrationReportStoredEventListener(
            inbox, reports, mapper, Clock.fixed(NOW, ZoneOffset.UTC));
    Message message = new Message(mapper.writeValueAsBytes(event));

    listener.handle(message);
    listener.handle(message);

    verify(reports).complete(event.reportRequestId(), event.generatedDocumentId(), true, null);
    verify(inbox).markProcessed(event.eventId(), NOW);
  }

  @Test
  void failedResultRequiresAnExplanationAndSupportedSchema() throws Exception {
    RegistrationReportingService reports = mock(RegistrationReportingService.class);
    ObjectMapper mapper = new ObjectMapper();
    RegistrationReportStoredEventListener listener =
        new RegistrationReportStoredEventListener(
            mock(StudentRecordsIntegrationInbox.class),
            reports,
            mapper,
            Clock.fixed(NOW, ZoneOffset.UTC));

    assertThatThrownBy(
            () -> listener.handle(new Message(mapper.writeValueAsBytes(event(1, false, " ")))))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(
            () -> listener.handle(new Message(mapper.writeValueAsBytes(event(99, true, null)))))
        .isInstanceOf(IllegalArgumentException.class);
    verify(reports, never())
        .complete(any(), any(), org.mockito.ArgumentMatchers.anyBoolean(), any());
  }

  private RegistrationReportStoredEvent event(int schemaVersion, boolean stored, String reason) {
    return new RegistrationReportStoredEvent(
        UUID.randomUUID(),
        schemaVersion,
        NOW,
        UUID.randomUUID(),
        UUID.randomUUID(),
        stored,
        reason);
  }
}
