package zw.ac.uz.emhare.admissions.reporting.application;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.function.Function;
import zw.ac.uz.emhare.common.report.ReportHeader;
import zw.ac.uz.emhare.common.report.ReportWorkbook;

/** One pass over the authorised rows, including paged report snapshots. @author Tinashe K */
record AdmissionsSpreadsheet<T>(
    String sheetName, List<String> headers, Iterable<T> rows, Function<T, List<String>> cells) {
  AdmissionsDetailedExport generate(
      String stem, AdmissionsDetailedExportFormat format, ReportHeader header) {
    return switch (format) {
      case CSV -> new AdmissionsDetailedExport(csv(), "text/csv;charset=UTF-8", stem + ".csv");
      case XLSX ->
          new AdmissionsDetailedExport(
              xlsx(header),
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
      String safeValue = ReportWorkbook.spreadsheetSafe(values.get(index));
      output.append('"').append(safeValue.replace("\"", "\"\"")).append('"');
    }
    output.append("\r\n");
  }

  private byte[] xlsx(ReportHeader header) {
    try (var output = new ReportOutput()) {
      ReportWorkbook.write(
          header,
          sheetName,
          headers,
          () ->
              java.util.stream.StreamSupport.stream(rows.spliterator(), false)
                  .map(cells)
                  .iterator(),
          output);
      return output.toByteArray();
    } catch (IOException exception) {
      throw new IllegalStateException("Excel report could not be generated.", exception);
    }
  }
}
