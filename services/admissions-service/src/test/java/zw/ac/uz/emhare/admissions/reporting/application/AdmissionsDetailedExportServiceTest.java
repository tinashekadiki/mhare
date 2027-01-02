package zw.ac.uz.emhare.admissions.reporting.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import zw.ac.uz.emhare.admissions.reporting.infrastructure.persistence.AdmissionsDetailedExportRow;
import zw.ac.uz.emhare.admissions.reporting.infrastructure.persistence.AdmissionsPipelineReportRepository;
import zw.ac.uz.emhare.common.report.ReportHeader.Signatory;

/**
 * @author Tinashe K
 */
@ExtendWith(MockitoExtension.class)
class AdmissionsDetailedExportServiceTest {

  private static final Instant GENERATED_AT = Instant.parse("2026-08-14T08:30:00Z");

  @Mock private AdmissionsPipelineReportRepository reportRepository;

  @Test
  void preparedRegisterReadsTheRowsOnceForEveryFormat() throws Exception {
    var query = AdmissionsPipelineReportQuery.empty();
    when(reportRepository.findDetailedExportRows(query)).thenReturn(List.of(row("A123456")));
    var prepared = service().prepare(query);
    for (var format : AdmissionsDetailedExportFormat.values()) {
      assertTrue(prepared.write(format).content().length > 100);
    }
    org.mockito.Mockito.verify(reportRepository).findDetailedExportRows(query);
  }

  @Test
  void export_shouldCreateAnExcelCompatibleCsvWithoutFormulaInjection() {
    AdmissionsPipelineReportQuery query = AdmissionsPipelineReportQuery.empty();
    when(reportRepository.findDetailedExportRows(query)).thenReturn(List.of(row("=A123456")));
    AdmissionsDetailedExportService service = service();

    AdmissionsDetailedExport export = service.export(query, AdmissionsDetailedExportFormat.CSV);

    String csv = new String(export.content(), StandardCharsets.UTF_8);
    assertEquals("text/csv;charset=UTF-8", export.contentType());
    assertEquals("admissions-applications-20260814-103000.csv", export.fileName());
    assertTrue(csv.startsWith("\uFEFF\"Application number\",\"Applicant name\""));
    assertTrue(csv.contains("'=A123456"));
    org.assertj.core.api.Assertions.assertThat(csv).doesNotContain("A987654", "Applicant number");
    assertTrue(csv.contains("\"Doe, Jane\""));
    assertTrue(csv.contains("Other qualifications"));
    assertTrue(csv.contains("English B"));
    assertTrue(csv.contains("Physics A"));
    assertTrue(csv.contains("Accounting A (82.5)"));
    assertTrue(csv.contains("1. HCS - Computer Science | 2. HACC - Accountancy"));
  }

  @Test
  void export_shouldCreateARealXlsxWorkbookWithTheDetailedRegister() throws Exception {
    AdmissionsPipelineReportQuery query = AdmissionsPipelineReportQuery.empty();
    when(reportRepository.findDetailedExportRows(query)).thenReturn(List.of(row("A123456")));
    AdmissionsDetailedExportService service = service();

    AdmissionsDetailedExport export = service.export(query, AdmissionsDetailedExportFormat.XLSX);

    assertEquals(
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", export.contentType());
    assertEquals("admissions-applications-20260814-103000.xlsx", export.fileName());
    assertEquals("PK", new String(export.content(), 0, 2, StandardCharsets.US_ASCII));
    String sheetXml = zipEntry(export.content(), "xl/worksheets/sheet1.xml");
    String sharedStrings = zipEntry(export.content(), "xl/sharedStrings.xml");
    assertTrue(sheetXml.contains("<autoFilter"));
    assertTrue(sharedStrings.contains("Application number"));
    org.assertj.core.api.Assertions.assertThat(sharedStrings)
        .doesNotContain("A987654", "Applicant number");
    assertTrue(sharedStrings.contains("Doe, Jane"));
    assertTrue(sharedStrings.contains("Other qualifications"));
    assertTrue(sharedStrings.contains("English B"));
    assertTrue(sharedStrings.contains("Physics A"));
    assertTrue(sharedStrings.contains("Accounting A (82.5)"));
    assertTrue(sharedStrings.contains("1. HCS - Computer Science | 2. HACC - Accountancy"));
  }

  @Test
  void export_shouldCreateAPaginatedPdfRegister() {
    AdmissionsPipelineReportQuery query = AdmissionsPipelineReportQuery.empty();
    when(reportRepository.findDetailedExportRows(query)).thenReturn(List.of(row("A123456")));
    AdmissionsDetailedExportService service = service();

    AdmissionsDetailedExport export = service.export(query, AdmissionsDetailedExportFormat.PDF);

    assertEquals("application/pdf", export.contentType());
    assertEquals("admissions-applications-20260814-103000.pdf", export.fileName());
    assertEquals("%PDF", new String(export.content(), 0, 4, StandardCharsets.US_ASCII));
    assertTrue(export.content().length > 500);
  }

  @Test
  void keepsTheLastApplicationWithItsSignatureAndUsesLocalSubmissionTime() throws Exception {
    var query = AdmissionsPipelineReportQuery.empty();
    when(reportRepository.findDetailedExportRows(query))
        .thenReturn(
            java.util.stream.IntStream.rangeClosed(1, 6).mapToObj(i -> row("A00" + i)).toList());
    var exporter =
        new AdmissionsDetailedExportService(
            reportRepository,
            Clock.fixed(GENERATED_AT, ZoneOffset.UTC),
            Optional.of(
                (code, asAt, scope) ->
                    List.of(new Signatory("Checked by", "A. Example", "Registrar"))));
    var prepared = exporter.prepare(query);
    try (var book =
            new org.apache.poi.xssf.usermodel.XSSFWorkbook(
                new java.io.ByteArrayInputStream(
                    prepared.write(AdmissionsDetailedExportFormat.XLSX).content()));
        var pdf = Loader.loadPDF(prepared.write(AdmissionsDetailedExportFormat.PDF).content())) {
      var sheet = book.getSheetAt(0);
      var signer = sheet.getRow(sheet.getLastRowNum());
      assertEquals("Checked by", signer.getCell(0).toString());
      assertEquals("A. Example", signer.getCell(1).toString());
      assertEquals("Registrar", signer.getCell(2).toString());
      var reader = new PDFTextStripper();
      reader.setStartPage(pdf.getNumberOfPages());
      org.assertj.core.api.Assertions.assertThat(reader.getText(pdf))
          .contains("A006", "Signature", "13 Aug 2026", "12:15", "Under review")
          .doesNotContain("A987654", "UNDER_REVIEW", "2026-08-13T");
    }
  }

  @Test
  void format_shouldAcceptCaseInsensitiveValuesAndRejectUnsupportedFormats() {
    assertEquals(
        AdmissionsDetailedExportFormat.XLSX, AdmissionsDetailedExportFormat.from(" xLsX "));
    org.junit.jupiter.api.Assertions.assertThrows(
        IllegalArgumentException.class, () -> AdmissionsDetailedExportFormat.from("xml"));
    org.junit.jupiter.api.Assertions.assertThrows(
        IllegalArgumentException.class, () -> AdmissionsDetailedExportFormat.from(null));
  }

  @Test
  void export_shouldGenerateEveryFormatForAnEmptyResult() {
    AdmissionsPipelineReportQuery query = AdmissionsPipelineReportQuery.empty();
    when(reportRepository.findDetailedExportRows(query)).thenReturn(List.of());
    AdmissionsDetailedExportService service = service();

    AdmissionsDetailedExport csv = service.export(query, AdmissionsDetailedExportFormat.CSV);
    AdmissionsDetailedExport xlsx = service.export(query, AdmissionsDetailedExportFormat.XLSX);
    AdmissionsDetailedExport pdf = service.export(query, AdmissionsDetailedExportFormat.PDF);

    assertEquals(1, new String(csv.content(), StandardCharsets.UTF_8).lines().count());
    assertEquals("PK", new String(xlsx.content(), 0, 2, StandardCharsets.US_ASCII));
    assertEquals("%PDF", new String(pdf.content(), 0, 4, StandardCharsets.US_ASCII));
  }

  @Test
  void export_shouldRepresentMissingValuesAndProtectEverySpreadsheetFormulaPrefix() {
    AdmissionsPipelineReportQuery query = AdmissionsPipelineReportQuery.empty();
    AdmissionsDetailedExportRow sparseRow =
        new AdmissionsDetailedExportRow(
            UUID.randomUUID(),
            "+APP",
            null,
            "DRAFT",
            "PENDING",
            null,
            null,
            null,
            null,
            "A987654",
            "@Applicant 📄",
            "\tmail@example.test",
            "\r077",
            null,
            null,
            null,
            null,
            null,
            null,
            "-A123");
    when(reportRepository.findDetailedExportRows(query)).thenReturn(List.of(sparseRow));
    AdmissionsDetailedExportService service = service();

    String csv =
        new String(
            service.export(query, AdmissionsDetailedExportFormat.CSV).content(),
            StandardCharsets.UTF_8);
    AdmissionsDetailedExport pdf = service.export(query, AdmissionsDetailedExportFormat.PDF);

    assertTrue(csv.contains("'+APP"));
    assertTrue(csv.contains("'-A123"));
    assertTrue(csv.contains("'@Applicant"));
    assertTrue(csv.contains("'\tmail@example.test"));
    assertTrue(csv.contains("'\r077"));
    assertEquals("%PDF", new String(pdf.content(), 0, 4, StandardCharsets.US_ASCII));
  }

  @Test
  void mixedIntakesAndRoutesStayInTheirOwnColumnsAndMissingResultsStayEmpty() throws Exception {
    var query = AdmissionsPipelineReportQuery.empty();
    var second =
        new AdmissionsDetailedExportRow(
            UUID.randomUUID(),
            "APP-SECOND",
            null,
            "DRAFT",
            "PENDING",
            "JAN27",
            "JAN27",
            "PG",
            null,
            "A0002",
            "S. Dube",
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null);
    when(reportRepository.findDetailedExportRows(query)).thenReturn(List.of(row("A0001"), second));
    try (var pdf =
        Loader.loadPDF(service().export(query, AdmissionsDetailedExportFormat.PDF).content())) {
      var text = new PDFTextStripper().getText(pdf);
      org.assertj.core.api.Assertions.assertThat(text)
          .contains(
              "Intake", "Route", "JAN27", "PG", "APP-SECOND", "S. Dube", "English B", "Physics A")
          .doesNotContain("null");
      assertEquals(1, text.split("JAN27", -1).length - 1);
    }
  }

  @Test
  void pdfExport_shouldAddPagesForLargeApplicationRegisters() throws Exception {
    AdmissionsPipelineReportQuery query = AdmissionsPipelineReportQuery.empty();
    List<AdmissionsDetailedExportRow> rows =
        java.util.stream.IntStream.range(0, 60)
            .mapToObj(index -> row("A" + String.format("%06d", index)))
            .toList();
    when(reportRepository.findDetailedExportRows(query)).thenReturn(rows);

    byte[] content = service().export(query, AdmissionsDetailedExportFormat.PDF).content();

    try (org.apache.pdfbox.pdmodel.PDDocument document = Loader.loadPDF(content)) {
      assertTrue(document.getNumberOfPages() > 1);
      var page = document.getPage(0).getMediaBox();
      assertTrue(page.getWidth() > page.getHeight());
      for (int number = 1; number <= document.getNumberOfPages(); number++) {
        var reader = new PDFTextStripper();
        reader.setStartPage(number);
        reader.setEndPage(number);
        org.assertj.core.api.Assertions.assertThat(reader.getText(document))
            .contains(
                "Application",
                "Applicant",
                "Doe, Jane",
                "jane@example.test",
                "+263771234567",
                "Status",
                "Payment",
                "Submitted",
                "Points",
                "Programme choices")
            .doesNotContain("Contact:", "Payment:", "Programme choices:", "Category:");
      }
      String text = new PDFTextStripper().getText(document);
      assertTrue(text.contains("UNIVERSITY OF ZIMBABWE"));
      assertTrue(text.contains("AS AT"));
      org.assertj.core.api.Assertions.assertThat(text)
          .contains(
              "Undergraduate",
              "August 2026",
              "O Level",
              "A Level",
              "Other qualifications",
              "Accounting A (82.5)");
      assertTrue(text.contains("Page 1 of " + document.getNumberOfPages()));
      assertTrue(text.contains("Continued"));
    }
  }

  private AdmissionsDetailedExportService service() {
    return new AdmissionsDetailedExportService(
        reportRepository, Clock.fixed(GENERATED_AT, ZoneOffset.ofHours(2)), Optional.empty());
  }

  private static AdmissionsDetailedExportRow row(String applicationNumber) {
    return new AdmissionsDetailedExportRow(
        UUID.randomUUID(),
        applicationNumber,
        Instant.parse("2026-08-13T10:15:00Z"),
        "UNDER_REVIEW",
        "PAID",
        "AUG-2026",
        "August 2026",
        "UNDERGRAD",
        "Undergraduate",
        "A987654",
        "Doe, Jane",
        "jane@example.test",
        "+263771234567",
        "LOCAL",
        "FEMALE",
        new java.math.BigDecimal("14.00"),
        "1. HCS - Computer Science | 2. HACC - Accountancy",
        "2019\nEnglish B",
        "2021\nPhysics A",
        "Diploma · 2024\nAccounting A (82.5)");
  }

  private static String zipEntry(byte[] content, String requestedName) throws Exception {
    try (ZipInputStream zipInput = new ZipInputStream(new ByteArrayInputStream(content))) {
      ZipEntry entry;
      while ((entry = zipInput.getNextEntry()) != null) {
        if (requestedName.equals(entry.getName())) {
          return new String(zipInput.readAllBytes(), StandardCharsets.UTF_8);
        }
      }
    }
    throw new AssertionError("Missing XLSX entry " + requestedName);
  }
}
