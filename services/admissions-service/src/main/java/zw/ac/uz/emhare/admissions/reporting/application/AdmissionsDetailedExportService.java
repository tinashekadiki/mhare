package zw.ac.uz.emhare.admissions.reporting.application;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Optional;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import zw.ac.uz.emhare.admissions.reporting.infrastructure.persistence.AdmissionsDetailedExportRow;
import zw.ac.uz.emhare.admissions.reporting.infrastructure.persistence.AdmissionsPipelineReportRepository;
import zw.ac.uz.emhare.common.report.ReportHeader;
import zw.ac.uz.emhare.common.report.ReportHeader.*;
import zw.ac.uz.emhare.common.report.ReportPdf;
import zw.ac.uz.emhare.common.report.ReportSignatories;

/** Generates application-level operational reports in portable formats. @author Tinashe K */
@Service
public class AdmissionsDetailedExportService {

  private static final String[] HEADERS = {
    "Application number",
    "Applicant name",
    "Email",
    "Phone",
    "Intake code",
    "Intake name",
    "Application route code",
    "Application route",
    "Status",
    "Payment status",
    "Submitted at",
    "Total points",
    "Applicant category",
    "Gender",
    "Programme choices",
    "O Level",
    "A Level",
    "Other qualifications"
  };
  private static final DateTimeFormatter FILE_TIMESTAMP =
      DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");
  private final Optional<ReportSignatories<AdmissionsPipelineReportQuery>> signatories;
  private final AdmissionsPipelineReportRepository reportRepository;
  private final Clock clock;

  public AdmissionsDetailedExportService(
      AdmissionsPipelineReportRepository reportRepository,
      Clock clock,
      Optional<ReportSignatories<AdmissionsPipelineReportQuery>> signatories) {
    this.signatories = signatories;
    this.reportRepository = reportRepository;
    this.clock = clock;
  }

  @Transactional(
      readOnly = true,
      isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ,
      timeout = 480)
  public AdmissionsDetailedExport export(
      AdmissionsPipelineReportQuery query, AdmissionsDetailedExportFormat format) {
    Instant generatedAt = Instant.now(clock);
    List<AdmissionsDetailedExportRow> rows = reportRepository.findDetailedExportRows(query);
    AdmissionsReportJobs.checkLimit(format, rows.size());
    String stem =
        "admissions-applications-" + FILE_TIMESTAMP.withZone(clock.getZone()).format(generatedAt);
    return switch (format) {
      case CSV -> new AdmissionsDetailedExport(csv(rows), "text/csv;charset=UTF-8", stem + ".csv");
      case XLSX ->
          new AdmissionsDetailedExport(
              xlsx(rows),
              "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
              stem + ".xlsx");
      case PDF ->
          new AdmissionsDetailedExport(
              pdf(rows, generatedAt, query), "application/pdf", stem + ".pdf");
    };
  }

  private static byte[] csv(List<AdmissionsDetailedExportRow> rows) {
    var out = new ReportOutput();
    var line = new StringBuilder("\uFEFF");
    appendCsvRow(line, List.of(HEADERS));
    out.writeBytes(line.toString().getBytes(StandardCharsets.UTF_8));
    for (var row : rows) {
      line.setLength(0);
      appendCsvRow(line, values(row));
      out.writeBytes(line.toString().getBytes(StandardCharsets.UTF_8));
    }
    return out.toByteArray();
  }

  private static void appendCsvRow(StringBuilder output, List<String> values) {
    for (int index = 0; index < values.size(); index++) {
      if (index > 0) output.append(',');
      String safeValue = spreadsheetSafe(values.get(index));
      output.append('"').append(safeValue.replace("\"", "\"\"")).append('"');
    }
    output.append("\r\n");
  }

  private static byte[] xlsx(List<AdmissionsDetailedExportRow> rows) {
    try (SXSSFWorkbook workbook = new SXSSFWorkbook(null, 100, true, true);
        ByteArrayOutputStream output = new ReportOutput()) {
      workbook.setZip64Mode(org.apache.commons.compress.archivers.zip.Zip64Mode.AsNeeded);
      Sheet sheet = workbook.createSheet("Applications");
      CellStyle headerStyle = headerStyle(workbook);
      Row header = sheet.createRow(0);
      for (int index = 0; index < HEADERS.length; index++) {
        header.createCell(index).setCellValue(HEADERS[index]);
        header.getCell(index).setCellStyle(headerStyle);
      }
      CellStyle dataStyle = workbook.createCellStyle();
      dataStyle.setWrapText(true);
      dataStyle.setVerticalAlignment(org.apache.poi.ss.usermodel.VerticalAlignment.TOP);
      int rowNumber = 1;
      for (AdmissionsDetailedExportRow exportRow : rows) {
        Row row = sheet.createRow(rowNumber++);
        List<String> values = values(exportRow);
        for (int index = 0; index < values.size(); index++) {
          var cell = row.createCell(index);
          cell.setCellValue(spreadsheetSafe(values.get(index)));
          cell.setCellStyle(dataStyle);
        }
      }
      sheet.createFreezePane(0, 1);
      sheet.setAutoFilter(
          new org.apache.poi.ss.util.CellRangeAddress(
              0, Math.max(0, rowNumber - 1), 0, HEADERS.length - 1));
      for (int index = 0; index < HEADERS.length; index++) {
        sheet.setColumnWidth(index, Math.min(columnWidth(index), 255 * 256));
      }
      workbook.write(output);
      return output.toByteArray();
    } catch (IOException exception) {
      throw new IllegalStateException(
          "The Excel admissions report could not be generated.", exception);
    }
  }

  private static CellStyle headerStyle(Workbook workbook) {
    Font font = workbook.createFont();
    font.setBold(true);
    font.setColor(IndexedColors.WHITE.getIndex());
    CellStyle style = workbook.createCellStyle();
    style.setFont(font);
    style.setFillForegroundColor(IndexedColors.DARK_BLUE.getIndex());
    style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
    return style;
  }

  private static int columnWidth(int index) {
    return switch (HEADERS[index]) {
      case "Applicant name", "Intake name", "Application route" -> 28 * 256;
      case "Email" -> 32 * 256;
      case "Programme choices", "O Level", "A Level", "Other qualifications" -> 72 * 256;
      default -> 20 * 256;
    };
  }

  private byte[] pdf(
      List<AdmissionsDetailedExportRow> rows,
      Instant generatedAt,
      AdmissionsPipelineReportQuery query) {
    var register =
        new AdmissionsApplicationRegister(
            rows, AdmissionsReportFilters.labels(query, reportRepository));
    var header =
        ReportHeader.snapshot(
                "Admissions application register",
                Orientation.LANDSCAPE,
                generatedAt,
                clock.instant(),
                register.filters())
            .withSignatories(
                signatories
                    .map(
                        policy ->
                            policy.resolve("DETAILED_APPLICATION_REGISTER", generatedAt, query))
                    .orElseGet(List::of));
    var output = new ReportOutput();
    try {
      ReportPdf.write(header, output, register::draw);
      return output.toByteArray();
    } catch (IOException exception) {
      throw new IllegalStateException(
          "The PDF admissions report could not be generated.", exception);
    }
  }

  private static List<String> values(AdmissionsDetailedExportRow row) {
    return List.of(
        text(row.applicationNumber()),
        text(row.applicantName()),
        text(row.primaryEmail()),
        text(row.primaryPhone()),
        text(row.intakeCode()),
        text(row.intakeName()),
        text(row.applicationTypeCode()),
        text(row.applicationTypeName()),
        text(row.applicationStatus()),
        text(row.paymentStatus()),
        instant(row.submittedAt()),
        decimal(row.calculatedTotalPoints()),
        text(row.applicantCategoryCode()),
        text(row.genderCode()),
        text(row.programmeChoices()),
        text(row.oLevelResults()),
        text(row.aLevelResults()),
        text(row.otherQualifications()));
  }

  private static String spreadsheetSafe(String value) {
    if (value.isEmpty()) return value;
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

  private static String text(String value) {
    return value == null ? "" : value;
  }

  private static String instant(Instant value) {
    return value == null ? "" : value.toString();
  }

  private static String decimal(BigDecimal value) {
    return value == null ? "" : value.stripTrailingZeros().toPlainString();
  }
}
