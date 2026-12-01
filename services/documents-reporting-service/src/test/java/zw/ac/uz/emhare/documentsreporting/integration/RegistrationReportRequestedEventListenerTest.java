package zw.ac.uz.emhare.documentsreporting.integration;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import tools.jackson.databind.ObjectMapper;
import zw.ac.uz.emhare.common.messaging.RegistrationReportRequestedEvent;
import zw.ac.uz.emhare.documentsreporting.document.infrastructure.persistence.GeneratedDocumentRepository;
import zw.ac.uz.emhare.documentsreporting.document.infrastructure.persistence.model.GeneratedDocument;
import zw.ac.uz.emhare.documentsreporting.infrastructure.messaging.model.DocumentsReportingIntegrationInbox;
import zw.ac.uz.emhare.documentsreporting.infrastructure.persistence.messaging.DocumentsReportingIntegrationInboxRepository;

/** Registration report inbox idempotency and envelope validation. @author Tinashe K */
class RegistrationReportRequestedEventListenerTest {
  private static final Instant NOW = Instant.parse("2026-09-02T08:00:00Z");

  @Test
  void duplicateRequestMaterialisesOneGeneratedDocument() throws Exception {
    var inboxes = mock(DocumentsReportingIntegrationInboxRepository.class);
    var documents = mock(GeneratedDocumentRepository.class);
    var outbox = mock(DocumentVerificationOutboxService.class);
    var claimed = mock(DocumentsReportingIntegrationInbox.class);
    var processed = mock(DocumentsReportingIntegrationInbox.class);
    var generated = mock(GeneratedDocument.class);
    var mapper = new ObjectMapper();
    var event = event(RegistrationReportRequestedEvent.CURRENT_SCHEMA_VERSION, "{}");
    when(processed.getProcessedAt()).thenReturn(NOW);
    when(inboxes.findById(event.eventId())).thenReturn(Optional.empty(), Optional.of(processed));
    when(inboxes.save(any())).thenReturn(claimed);
    when(documents.findBySourceRegistrationReportRequestIdAndDeletedAtIsNull(
            event.reportRequestId()))
        .thenReturn(Optional.empty());
    when(documents.save(any(GeneratedDocument.class))).thenReturn(generated);
    when(generated.getStatus()).thenReturn(GeneratedDocument.Status.REQUESTED);
    var listener =
        new RegistrationReportRequestedEventListener(
            inboxes, documents, outbox, mapper, Clock.fixed(NOW, ZoneOffset.UTC));
    Message message = new Message(mapper.writeValueAsBytes(event));

    listener.receive(message);
    listener.receive(message);

    verify(documents, times(1)).save(any(GeneratedDocument.class));
    verify(claimed).markProcessed(NOW);
  }

  @Test
  void rejectsUnsupportedVersionsInvalidScopeAndOversizedSnapshots() throws Exception {
    var mapper = new ObjectMapper();
    var listener =
        new RegistrationReportRequestedEventListener(
            mock(DocumentsReportingIntegrationInboxRepository.class),
            mock(GeneratedDocumentRepository.class),
            mock(DocumentVerificationOutboxService.class),
            mapper,
            Clock.fixed(NOW, ZoneOffset.UTC));

    assertThrows(
        IllegalArgumentException.class,
        () -> listener.receive(new Message(mapper.writeValueAsBytes(event(99, "{}")))));
    RegistrationReportRequestedEvent invalidScope =
        event(RegistrationReportRequestedEvent.CURRENT_SCHEMA_VERSION, "[]");
    assertThrows(
        IllegalArgumentException.class,
        () -> listener.receive(new Message(mapper.writeValueAsBytes(invalidScope))));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            listener.receive(
                new Message("not-json".getBytes(java.nio.charset.StandardCharsets.UTF_8))));
  }

  @Test
  void validatesEveryRequiredEnvelopeFieldAndBoundedSnapshot() throws Exception {
    var mapper = new ObjectMapper();
    var inboxes = mock(DocumentsReportingIntegrationInboxRepository.class);
    var listener =
        new RegistrationReportRequestedEventListener(
            inboxes,
            mock(GeneratedDocumentRepository.class),
            mock(DocumentVerificationOutboxService.class),
            mapper,
            Clock.fixed(NOW, ZoneOffset.UTC));
    Map<String, Object> valid =
        mapper.convertValue(
            event(RegistrationReportRequestedEvent.CURRENT_SCHEMA_VERSION, "{}"), Map.class);
    for (String field :
        List.of(
            "eventId",
            "occurredAt",
            "reportRequestId",
            "reportType",
            "outputFormat",
            "scopeJson",
            "columns",
            "rows",
            "requestedByUserId",
            "requestedAt")) {
      Map<String, Object> payload = new LinkedHashMap<>(valid);
      payload.put(field, null);
      assertThrows(
          IllegalArgumentException.class,
          () -> listener.receive(new Message(mapper.writeValueAsBytes(payload))));
    }
    for (Map.Entry<String, Object> invalid :
        List.<Map.Entry<String, Object>>of(
            Map.entry("reportType", " "),
            Map.entry("outputFormat", " "),
            Map.entry("columns", List.of()),
            Map.entry("columns", java.util.Collections.nCopies(65, "Column")),
            Map.entry("rows", java.util.Collections.nCopies(10_001, Map.of())))) {
      Map<String, Object> payload = new LinkedHashMap<>(valid);
      payload.put(invalid.getKey(), invalid.getValue());
      assertThrows(
          IllegalArgumentException.class,
          () -> listener.receive(new Message(mapper.writeValueAsBytes(payload))));
    }
    Map<String, Object> invalidScope = new LinkedHashMap<>(valid);
    invalidScope.put("scopeJson", "not-json");
    assertThrows(
        IllegalArgumentException.class,
        () -> listener.receive(new Message(mapper.writeValueAsBytes(invalidScope))));
    verify(inboxes, org.mockito.Mockito.never()).save(any());
  }

  private RegistrationReportRequestedEvent event(int schemaVersion, String scope) {
    return new RegistrationReportRequestedEvent(
        UUID.randomUUID(),
        schemaVersion,
        NOW,
        UUID.randomUUID(),
        "REGISTRATION_PROGRESS",
        "PDF",
        scope,
        List.of("Student number"),
        List.of(Map.of("Student number", "R260001A")),
        UUID.randomUUID(),
        NOW);
  }
}
