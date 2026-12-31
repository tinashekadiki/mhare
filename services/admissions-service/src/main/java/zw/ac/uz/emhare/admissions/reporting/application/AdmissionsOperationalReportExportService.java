package zw.ac.uz.emhare.admissions.reporting.application;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.Clock;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.springframework.stereotype.Service;
import zw.ac.uz.emhare.admissions.reporting.infrastructure.persistence.AdmissionsPipelineReportRepository;
import zw.ac.uz.emhare.common.report.ReportHeader;
import zw.ac.uz.emhare.common.report.ReportHeader.*;
import zw.ac.uz.emhare.common.report.ReportSignatories;

/** Reusable governed XLSX/PDF renderer for operational report datasets. @author Tinashe K */
@Service
public class AdmissionsOperationalReportExportService {

  private static final DateTimeFormatter FILE_TIME = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");
  private final AdmissionsOperationalReportService reportService;
  private final Clock clock;
  private final AdmissionsPipelineReportRepository filters;
  private final Optional<ReportSignatories<AdmissionsPipelineReportQuery>> signatories;

  public AdmissionsOperationalReportExportService(
      AdmissionsOperationalReportService reportService,
      Clock clock,
      AdmissionsPipelineReportRepository filters,
      Optional<ReportSignatories<AdmissionsPipelineReportQuery>> signatories) {
    this.filters = filters;
    this.signatories = signatories;
    this.reportService = reportService;
    this.clock = clock;
  }

  public AdmissionsDetailedExport export(
      AdmissionsReportCode reportCode,
      AdmissionsPipelineReportQuery query,
      AdmissionsDetailedExportFormat format) {
    return render(reportService.generate(reportCode, query), format, query);
  }

  public AdmissionsDetailedExport render(
      AdmissionsOperationalReport report,
      AdmissionsDetailedExportFormat format,
      AdmissionsPipelineReportQuery filters) {
    AdmissionsReportCode reportCode = report.definition().code();
    if (reportCode == AdmissionsReportCode.OFFER_LETTERS) {
      throw new IllegalArgumentException(
          "Offer-letter PDFs and emails must be generated from the governed offer-letter"
              + " workspace.");
    }
    String formatCode =
        format == AdmissionsDetailedExportFormat.XLSX
            ? "XLSX"
            : format == AdmissionsDetailedExportFormat.PDF ? "PDF" : "CSV";
    if (!report.definition().formats().contains(formatCode)) {
      throw new IllegalArgumentException(formatCode + " is not enabled for this report family.");
    }
    String stem =
        reportCode.name().toLowerCase(Locale.ROOT).replace('_', '-')
            + "-"
            + FILE_TIME.withZone(clock.getZone()).format(report.generatedAt());
    return switch (format) {
      case XLSX ->
          new AdmissionsDetailedExport(
              xlsx(report),
              "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
              stem + ".xlsx");
      case PDF ->
          new AdmissionsDetailedExport(pdf(report, filters), "application/pdf", stem + ".pdf");
      case CSV -> throw new IllegalArgumentException("CSV is not enabled for this report family.");
    };
  }

  private static byte[] xlsx(AdmissionsOperationalReport report) {
    try (SXSSFWorkbook workbook = new SXSSFWorkbook(100);
        ByteArrayOutputStream output = new ReportOutput()) {
      Sheet sheet = workbook.createSheet("Report");
      CellStyle headerStyle = workbook.createCellStyle();
      org.apache.poi.ss.usermodel.Font headerFont = workbook.createFont();
      headerFont.setBold(true);
      headerFont.setColor(IndexedColors.WHITE.getIndex());
      headerStyle.setFont(headerFont);
      headerStyle.setFillForegroundColor(IndexedColors.GREY_80_PERCENT.getIndex());
      headerStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
      Row header = sheet.createRow(0);
      for (int index = 0; index < report.columns().size(); index++) {
        header.createCell(index).setCellValue(report.columns().get(index).label());
        header.getCell(index).setCellStyle(headerStyle);
      }
      int rowIndex = 1;
      for (List<String> values : report.rows()) {
        Row row = sheet.createRow(rowIndex++);
        for (int column = 0; column < values.size(); column++) {
          row.createCell(column).setCellValue(spreadsheetSafe(values.get(column)));
        }
      }
      sheet.createFreezePane(0, 1);
      if (!report.columns().isEmpty()) {
        sheet.setAutoFilter(
            new org.apache.poi.ss.util.CellRangeAddress(
                0, Math.max(0, rowIndex - 1), 0, report.columns().size() - 1));
      }
      for (int index = 0; index < report.columns().size(); index++)
        sheet.setColumnWidth(index, 24 * 256);
      workbook.write(output);
      return output.toByteArray();
    } catch (IOException exception) {
      throw new IllegalStateException(
          "The Excel admissions report could not be generated.", exception);
    }
  }

  private byte[] pdf(AdmissionsOperationalReport report, AdmissionsPipelineReportQuery query) {
    try {
      var scope =
          java.util.Objects.requireNonNullElse(query, AdmissionsPipelineReportQuery.empty());
      var header =
          ReportHeader.snapshot(
                  report.definition().title(),
                  Orientation.LANDSCAPE,
                  report.generatedAt(),
                  clock.instant(),
                  AdmissionsReportFilters.labels(scope, filters))
              .withSignatories(
                  signatories
                      .map(
                          policy ->
                              policy.resolve(
                                  report.definition().code().name(), report.generatedAt(), scope))
                      .orElseGet(List::of));
      return AdmissionsOperationalReportPdfRenderer.render(report, header);
    } catch (IOException exception) {
      throw new IllegalStateException(
          "The PDF admissions report could not be generated.", exception);
    }
  }

  private static String spreadsheetSafe(String value) {
    if (value.isEmpty()) return "";
    char first = value.charAt(0);
    return first == '='
            || first == '+'
            || first == '-'
            || first == '@'
            || first == '\t'
            || first == '\r'
        ? "'" + value
        : value;
  }
}
