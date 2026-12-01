package zw.ac.uz.emhare.documentsreporting.document;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import zw.ac.uz.emhare.common.messaging.RegistrationReportRequestedEvent;
import zw.ac.uz.emhare.documentsreporting.document.infrastructure.persistence.model.GeneratedDocument;

/** Immutable registration-report snapshot validation and output semantics. @author Tinashe K */
class GeneratedDocumentSnapshotValidationTest {
  private static final Instant NOW = Instant.parse("2026-09-02T09:00:00Z");

  @Test
  void reportSnapshotRejectsEveryMissingRequiredFieldAndUnsupportedEnums() {
    RegistrationReportRequestedEvent valid =
        event(
            "ENROLMENT",
            "PDF",
            "{}",
            List.of("Student"),
            List.of(Map.of("Student", "R260001")),
            UUID.randomUUID(),
            UUID.randomUUID());
    List<RegistrationReportRequestedEvent> invalid =
        List.of(
            event("ENROLMENT", "PDF", "{}", List.of("Student"), List.of(), null, UUID.randomUUID()),
            event("ENROLMENT", "PDF", "{}", List.of("Student"), List.of(), UUID.randomUUID(), null),
            event(
                null,
                "PDF",
                "{}",
                List.of("Student"),
                List.of(),
                UUID.randomUUID(),
                UUID.randomUUID()),
            event(
                "ENROLMENT",
                null,
                "{}",
                List.of("Student"),
                List.of(),
                UUID.randomUUID(),
                UUID.randomUUID()),
            event(
                "ENROLMENT",
                "PDF",
                null,
                List.of("Student"),
                List.of(),
                UUID.randomUUID(),
                UUID.randomUUID()),
            event(
                "ENROLMENT",
                "PDF",
                " ",
                List.of("Student"),
                List.of(),
                UUID.randomUUID(),
                UUID.randomUUID()),
            event("ENROLMENT", "PDF", "{}", null, List.of(), UUID.randomUUID(), UUID.randomUUID()),
            event(
                "ENROLMENT",
                "PDF",
                "{}",
                List.of(),
                List.of(),
                UUID.randomUUID(),
                UUID.randomUUID()),
            event(
                "ENROLMENT",
                "PDF",
                "{}",
                Arrays.asList("Student", null),
                List.of(),
                UUID.randomUUID(),
                UUID.randomUUID()),
            event(
                "ENROLMENT",
                "PDF",
                "{}",
                List.of(" "),
                List.of(),
                UUID.randomUUID(),
                UUID.randomUUID()),
            event(
                "ENROLMENT",
                "PDF",
                "{}",
                List.of("Student"),
                null,
                UUID.randomUUID(),
                UUID.randomUUID()),
            event(
                "ENROLMENT",
                "PDF",
                "{}",
                List.of("Student"),
                Arrays.asList(Map.of(), null),
                UUID.randomUUID(),
                UUID.randomUUID()),
            event(
                "UNKNOWN",
                "PDF",
                "{}",
                List.of("Student"),
                List.of(),
                UUID.randomUUID(),
                UUID.randomUUID()),
            event(
                "ENROLMENT",
                "DOCX",
                "{}",
                List.of("Student"),
                List.of(),
                UUID.randomUUID(),
                UUID.randomUUID()));

    invalid.forEach(
        request ->
            assertThrows(
                IllegalArgumentException.class, () -> new GeneratedDocument(request, NOW)));
    assertEquals(
        "operational-registration-reports/enrolment/"
            + valid.reportRequestId()
            + "/REG-ENROLMENT-"
            + valid.reportRequestId()
            + ".pdf",
        new GeneratedDocument(valid, NOW).storageKey());
  }

  @Test
  void reportFormatsExposeGovernedContentTypesAndExtensions() {
    assertEquals(
        "application/pdf", GeneratedDocument.RegistrationReportOutputFormat.PDF.contentType());
    assertEquals("csv", GeneratedDocument.RegistrationReportOutputFormat.CSV.extension());
    assertEquals(
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        GeneratedDocument.RegistrationReportOutputFormat.XLSX.contentType());
  }

  private RegistrationReportRequestedEvent event(
      String reportType,
      String outputFormat,
      String scope,
      List<String> columns,
      List<Map<String, String>> rows,
      UUID requestId,
      UUID requestedBy) {
    return new RegistrationReportRequestedEvent(
        UUID.randomUUID(),
        RegistrationReportRequestedEvent.CURRENT_SCHEMA_VERSION,
        NOW,
        requestId,
        reportType,
        outputFormat,
        scope,
        columns,
        rows,
        requestedBy,
        NOW);
  }
}
