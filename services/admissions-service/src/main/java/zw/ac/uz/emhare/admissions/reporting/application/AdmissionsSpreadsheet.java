package zw.ac.uz.emhare.admissions.reporting.application;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.function.Function;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;

/** One pass over the authorised rows, including paged report snapshots. @author Tinashe K */
record AdmissionsSpreadsheet<T>(
    String sheetName, List<String> headers, Iterable<T> rows, Function<T, List<String>> cells) {
  AdmissionsDetailedExport generate(String stem, AdmissionsDetailedExportFormat format) {
    return switch (format) {
      case CSV -> new AdmissionsDetailedExport(csv(), "text/csv;charset=UTF-8", stem + ".csv");
      case XLSX ->
          new AdmissionsDetailedExport(
              xlsx(),
              "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
              stem + ".xlsx");
      case PDF -> throw new IllegalArgumentException("Use the report PDF template.");
    };
  }

  private byte[] csv() {
    var out = new ReportOutput();
    var line = new StringBuilder("\uFEFF");
    appendCsvRow(line, headers);
    out.writeBytes(line.toString().getBytes(StandardCharsets.UTF_8));
    for (var row : rows) {
      line.setLength(0);
      appendCsvRow(line, cells.apply(row));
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

  private byte[] xlsx() {
    try (SXSSFWorkbook workbook = new SXSSFWorkbook(null, 100, true, true);
        ByteArrayOutputStream output = new ReportOutput()) {
      workbook.setZip64Mode(org.apache.commons.compress.archivers.zip.Zip64Mode.AsNeeded);
      Sheet sheet = workbook.createSheet(sheetName);
      CellStyle headerStyle = headerStyle(workbook);
      Row header = sheet.createRow(0);
      for (int index = 0; index < headers.size(); index++) {
        header.createCell(index).setCellValue(headers.get(index));
        header.getCell(index).setCellStyle(headerStyle);
      }
      CellStyle dataStyle = workbook.createCellStyle();
      dataStyle.setWrapText(true);
      dataStyle.setVerticalAlignment(org.apache.poi.ss.usermodel.VerticalAlignment.TOP);
      int rowNumber = 1;
      for (T exportRow : rows) {
        Row row = sheet.createRow(rowNumber++);
        List<String> values = cells.apply(exportRow);
        for (int index = 0; index < values.size(); index++) {
          var cell = row.createCell(index);
          cell.setCellValue(spreadsheetSafe(values.get(index)));
          cell.setCellStyle(dataStyle);
        }
      }
      sheet.createFreezePane(0, 1);
      if (!headers.isEmpty())
        sheet.setAutoFilter(
            new org.apache.poi.ss.util.CellRangeAddress(
                0, Math.max(0, rowNumber - 1), 0, headers.size() - 1));
      for (int index = 0; index < headers.size(); index++) {
        sheet.setColumnWidth(index, columnWidth(index));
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

  private int columnWidth(int index) {
    return switch (headers.get(index)) {
      case "Applicant name", "Intake name", "Application route" -> 28 * 256;
      case "Email" -> 32 * 256;
      case "Programme choices", "Programmes", "O Level", "A Level", "Other qualifications" ->
          72 * 256;
      default -> 20 * 256;
    };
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
}
