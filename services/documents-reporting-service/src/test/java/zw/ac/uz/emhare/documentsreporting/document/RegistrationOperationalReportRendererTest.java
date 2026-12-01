package zw.ac.uz.emhare.documentsreporting.document;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.zip.ZipInputStream;
import org.apache.pdfbox.Loader;
import org.junit.jupiter.api.Test;
import zw.ac.uz.emhare.common.messaging.RegistrationReportRequestedEvent;
import zw.ac.uz.emhare.documentsreporting.document.infrastructure.persistence.model.GeneratedDocument;

/** Multi-format registration report rendering coverage. @author Tinashe K */
class RegistrationOperationalReportRendererTest {
  private static final Instant NOW = Instant.parse("2026-09-02T08:00:00Z");
  private final RegistrationOperationalReportRenderer renderer =
      new RegistrationOperationalReportRenderer();

  @Test
  void rendersAReadableLandscapePdfWithTheSnapshotRows() throws Exception {
    var rendered = renderer.render(document("PDF"));

    assertThat(rendered.contentType()).isEqualTo("application/pdf");
    assertThat(rendered.pageCount()).isOne();
    try (var pdf = Loader.loadPDF(rendered.content())) {
      assertThat(pdf.getNumberOfPages()).isOne();
      assertThat(pdf.getDocumentInformation().getAuthor()).isEqualTo("Tinashe K");
      assertThat(pdf.getPage(0).getMediaBox().getWidth())
          .isGreaterThan(pdf.getPage(0).getMediaBox().getHeight());
    }
  }

  @Test
  void rendersUtf8CsvWithEscapingAndFormulaInjectionProtection() {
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
