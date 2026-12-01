package zw.ac.uz.emhare.studentrecords.integration;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import tools.jackson.databind.ObjectMapper;
import zw.ac.uz.emhare.common.messaging.StudentIdentityCardStoredEvent;
import zw.ac.uz.emhare.studentrecords.identitycard.StudentIdentityCardService;

/** Official identity-card storage contract and inbox idempotency. @author Tinashe K */
class StudentIdentityCardStoredEventListenerTest {
  private static final Instant NOW = Instant.parse("2026-09-02T10:00:00Z");
  private final ObjectMapper mapper = new ObjectMapper();

  @Test
  void appliesAClaimedStorageResultExactlyOnce() throws Exception {
    StudentRecordsIntegrationInbox inbox = mock(StudentRecordsIntegrationInbox.class);
    StudentIdentityCardService cards = mock(StudentIdentityCardService.class);
    StudentIdentityCardStoredEvent event =
        event(UUID.randomUUID(), 1, UUID.randomUUID(), UUID.randomUUID(), NOW);
    when(inbox.claim(any(), any(), any(), any(), any())).thenReturn(true, false);
    StudentIdentityCardStoredEventListener listener =
        new StudentIdentityCardStoredEventListener(inbox, cards, mapper);
    Message message = new Message(mapper.writeValueAsBytes(event));

    listener.receive(message);
    listener.receive(message);

    verify(cards)
        .markStored(event.identityCardId(), event.cardVersion(), event.generatedDocumentId(), NOW);
    verify(inbox).markProcessed(event.eventId(), event.occurredAt());
  }

  @Test
  void malformedUnsupportedAndIncompleteEventsFailBeforeInboxClaiming() throws Exception {
    StudentRecordsIntegrationInbox inbox = mock(StudentRecordsIntegrationInbox.class);
    StudentIdentityCardService cards = mock(StudentIdentityCardService.class);
    StudentIdentityCardStoredEventListener listener =
        new StudentIdentityCardStoredEventListener(inbox, cards, mapper);
    assertThrows(
        IllegalArgumentException.class, () -> listener.receive(new Message("bad-json".getBytes())));
    for (StudentIdentityCardStoredEvent invalid :
        List.of(
            event(UUID.randomUUID(), 99, UUID.randomUUID(), UUID.randomUUID(), NOW),
            event(null, 1, UUID.randomUUID(), UUID.randomUUID(), NOW),
            event(UUID.randomUUID(), 1, null, UUID.randomUUID(), NOW),
            event(UUID.randomUUID(), 1, UUID.randomUUID(), null, NOW),
            event(UUID.randomUUID(), 1, UUID.randomUUID(), UUID.randomUUID(), null))) {
      assertThrows(
          IllegalArgumentException.class,
          () -> listener.receive(new Message(mapper.writeValueAsBytes(invalid))));
    }
    verify(inbox, never()).claim(any(), any(), any(), any(), any());
    verify(cards, never()).markStored(any(), anyInt(), any(), any());
  }

  private StudentIdentityCardStoredEvent event(
      UUID eventId, int schemaVersion, UUID cardId, UUID documentId, Instant storedAt) {
    return new StudentIdentityCardStoredEvent(
        eventId,
        schemaVersion,
        NOW,
        cardId,
        2,
        documentId,
        "SID-R260001-V2",
        "a".repeat(64),
        storedAt);
  }
}
