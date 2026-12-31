package zw.ac.uz.emhare.documentsreporting.document;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.zip.ZipInputStream;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import zw.ac.uz.emhare.common.messaging.RegistrationReportRequestedEvent;
import zw.ac.uz.emhare.common.report.ReportHeader.Signatory;
import zw.ac.uz.emhare.documentsreporting.document.infrastructure.persistence.model.GeneratedDocument;

/** Multi-format registration report rendering coverage. @author Tinashe K */
class RegistrationOperationalReportRendererTest {
  private static final Instant NOW = Instant.parse("2026-09-02T08:00:00Z");
  private final RegistrationOperationalReportRenderer renderer =
      new RegistrationOperationalReportRenderer(
          java.time.Clock.fixed(NOW.plusSeconds(3600), java.time.ZoneOffset.UTC),
          new JsonMapper(),
          Optional.empty());

  @Test
  void rendersAReadableLandscapePdfWithTheSnapshotRows() throws Exception {
    var snapshot = document("PDF");
    assertThat(snapshot.getTemplateVersion()).isEqualTo(2);
    var rendered = renderer.render(snapshot);

    assertThat(rendered.contentType()).isEqualTo("application/pdf");
    assertThat(rendered.pageCount()).isOne();
    try (var pdf = Loader.loadPDF(rendered.content())) {
      assertThat(pdf.getNumberOfPages()).isOne();
      assertThat(new PDFTextStripper().getText(pdf))
          .contains(
              "UNIVERSITY OF ZIMBABWE",
              "Registration progress",
              "AS AT",
              "2 Sep 2026",
              "Generated 2 Sep 2026, 11:00 CAT",
              "Page 1 of 1",
              "R260001A",
              "Moyo, Tariro")
          .doesNotContain("Scope:", "academicPeriodId", "Signature", "Sample data");
      assertThat(pdf.getDocumentInformation().getAuthor()).isEqualTo("Tinashe K");
      assertThat(pdf.getPage(0).getMediaBox().getWidth())
          .isGreaterThan(pdf.getPage(0).getMediaBox().getHeight());
    }
  }

  @Test
  void printsOnlyLabelledScopeAndAssignedSignatories() throws Exception {
    var source = org.mockito.Mockito.spy(document("PDF"));
    org.mockito.Mockito.when(source.getRegistrationReportScopeJson())
        .thenReturn(
            """
      {"academicPeriodId":"P-26","moduleId":"M-26","academicUnitId":"FAC-1","programmeId":"PROG-26","internal":"private"}
      """);
    org.mockito.Mockito.when(source.getRegistrationReportRows())
        .thenReturn(
            List.of(
                Map.of(
                    "Student number",
                    "A1",
                    "Programme code",
                    "HCS",
                    "Academic period",
                    "2026/1",
                    "Module code",
                    " ")));
    var signed =
        new RegistrationOperationalReportRenderer(
            java.time.Clock.fixed(NOW, java.time.ZoneOffset.UTC),
            new JsonMapper(),
            Optional.of(
                (code, at, scope) ->
                    List.of(new Signatory("Checked by", "A. Example", "Registrar"))));
    try (var pdf = Loader.loadPDF(signed.render(source).content())) {
      assertThat(new PDFTextStripper().getText(pdf))
          .contains("HCS", "2026/1", "FAC-1", "M-26", "A. Example", "Signature")
          .doesNotContain("private", "PROG-26", "P-26");
    }
  }

  @Test
  void rejectsDedicatedDocuments() {
    var offer = org.mockito.Mockito.mock(GeneratedDocument.class);
    org.mockito.Mockito.when(offer.getDocumentType())
        .thenReturn(GeneratedDocument.DocumentType.OFFER_LETTER);
    org.assertj.core.api.Assertions.assertThatThrownBy(() -> renderer.render(offer))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void rendersUtf8CsvWithEscapingAndFormulaInjectionProtection() {
    assertThat(document("CSV").getTemplateVersion()).isOne();
    var rendered = renderer.render(document("CSV"));
    String csv = new String(rendered.content(), StandardCharsets.UTF_8);

    assertThat(rendered.contentType()).isEqualTo("text/csv; charset=UTF-8");
    assertThat(csv)
        .startsWith("\uFEFF\"Student number\",\"Student name\"")
        .contains("\"R260001A\",\"'=2+2\"")
        .contains("\"R260002B\",\"Moyo, Tariro\"");
  }

  @Test
  void rendersAValidMinimalXlsxPackageWithFrozenHeadings() throws Exception {
    var rendered = renderer.render(document("XLSX"));

    assertThat(rendered.contentType())
        .isEqualTo("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
    try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(rendered.content()))) {
      List<String> entries = new java.util.ArrayList<>();
      java.util.zip.ZipEntry entry;
      while ((entry = zip.getNextEntry()) != null) entries.add(entry.getName());
      assertThat(entries)
          .contains(
              "[Content_Types].xml",
              "xl/workbook.xml",
              "xl/styles.xml",
              "xl/worksheets/sheet1.xml");
    }
  }

  private GeneratedDocument document(String outputFormat) {
    UUID requestId = UUID.fromString("10000000-0000-4000-8000-000000000001");
    return new GeneratedDocument(
        new RegistrationReportRequestedEvent(
            UUID.fromString("20000000-0000-4000-8000-000000000001"),
            RegistrationReportRequestedEvent.CURRENT_SCHEMA_VERSION,
            NOW,
            requestId,
            "REGISTRATION_PROGRESS",
            outputFormat,
            "{\"academicPeriodId\":null}",
            List.of("Student number", "Student name"),
            List.of(
                Map.of("Student number", "R260001A", "Student name", "=2+2"),
                Map.of("Student number", "R260002B", "Student name", "Moyo, Tariro")),
            UUID.fromString("30000000-0000-4000-8000-000000000001"),
            NOW),
        NOW);
  }
}
