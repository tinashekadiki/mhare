package zw.ac.uz.emhare.common.report;

import java.io.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;

/** Common streaming workbook for authorised report snapshots. @author Tinashe K */
public final class ReportWorkbook {
  private ReportWorkbook() {}

  public static void write(
      ReportHeader report,
      String sheetName,
      List<String> headers,
      Iterable<List<String>> rows,
      OutputStream output)
      throws IOException {
    try (var workbook = new SXSSFWorkbook(null, 100, true, true)) {
      workbook.setZip64Mode(org.apache.commons.compress.archivers.zip.Zip64Mode.AsNeeded);
      var sheet = workbook.createSheet(sheetName);
      int last = Math.max(2, headers.size() - 1);
      for (int i = 0; i <= last; i++)
        sheet.setColumnWidth(i, i < headers.size() ? columnWidth(headers.get(i)) : 24 * 256);
      band(sheet, 0, 1, last, "University of Zimbabwe", 16);
      band(sheet, 1, 1, last, report.title(), 14);
      band(
          sheet,
          2,
          1,
          last,
          report.period().label()
              + "  "
              + report.period().value()
              + "     ·     eMhare     "
              + DateTimeFormatter.ofPattern("d MMM uuuu HH:mm 'CAT'", Locale.ENGLISH)
                  .withZone(ReportHeader.HARARE)
                  .format(report.generatedAt()),
          10);
      var anchor = workbook.getCreationHelper().createClientAnchor();
      anchor.setCol2(1);
      anchor.setRow2(3);
      try (var crest =
          ReportWorkbook.class.getResourceAsStream("/report/university-of-zimbabwe-logo.png")) {
        var picture =
            sheet
                .createDrawingPatriarch()
                .createPicture(
                    anchor, workbook.addPicture(crest.readAllBytes(), Workbook.PICTURE_TYPE_PNG));
        picture.resize(
            85.0 / picture.getImageDimension().getWidth(),
            85.0 / picture.getImageDimension().getHeight());
      }
      int headings = 3;
      for (var field : report.filters())
        band(sheet, headings++, 0, last, field.label() + "    " + field.value(), 11);
      var style = headerStyle(workbook);
      var heading = sheet.createRow(headings);
      heading.setHeightInPoints(28);
      for (int i = 0; i < headers.size(); i++) {
        var cell = heading.createCell(i);
        cell.setCellStyle(style);
        cell.setCellValue(headers.get(i));
      }
      var data = workbook.createCellStyle();
      data.setWrapText(true);
      data.setVerticalAlignment(VerticalAlignment.TOP);
      int index = headings;
      for (var values : rows) {
        var row = sheet.createRow(++index);
        for (int i = 0; i < values.size(); i++) {
          var cell = row.createCell(i);
          cell.setCellStyle(data);
          cell.setCellValue(spreadsheetSafe(values.get(i)));
        }
      }
      sheet.createFreezePane(0, headings + 1);
      if (!headers.isEmpty())
        sheet.setAutoFilter(new CellRangeAddress(headings, index, 0, headers.size() - 1));
      sheet.setRepeatingRows(new CellRangeAddress(0, headings, -1, -1));
      sheet
          .getPrintSetup()
          .setLandscape(report.orientation() == ReportHeader.Orientation.LANDSCAPE);
      sheet.setFitToPage(true);
      sheet.getPrintSetup().setFitWidth((short) 1);
      sheet.getPrintSetup().setFitHeight((short) 0);
      sheet.getFooter().setRight("eMhare    Page &P of &N");
      workbook.write(output);
    }
  }

  private static void band(Sheet sheet, int index, int start, int last, String value, int size) {
    var book = sheet.getWorkbook();
    var font = book.createFont();
    font.setBold(true);
    font.setColor(IndexedColors.DARK_BLUE.getIndex());
    font.setFontHeightInPoints((short) size);
    var style = book.createCellStyle();
    style.setFont(font);
    style.setWrapText(true);
    style.setVerticalAlignment(VerticalAlignment.CENTER);
    if (index == 2) {
      style.setBottomBorderColor(IndexedColors.GOLD.getIndex());
      style.setBorderBottom(BorderStyle.MEDIUM);
    }
    var row = sheet.createRow(index);
    row.setHeightInPoints(
        (index == 0 ? 30 : 24)
            * Math.ceilDiv(
                Math.max(1, value.length()), (last - start + 1) * (size > 11 ? 13 : 17)));
    var cell = row.createCell(start);
    cell.setCellStyle(style);
    cell.setCellValue(value);
    sheet.addMergedRegion(new CellRangeAddress(index, index, start, last));
  }

  private static CellStyle headerStyle(Workbook workbook) {
    Font font = workbook.createFont();
    font.setBold(true);
    font.setColor(IndexedColors.WHITE.getIndex());
    CellStyle style = workbook.createCellStyle();
    style.setFont(font);
    style.setWrapText(true);
    style.setFillForegroundColor(IndexedColors.DARK_BLUE.getIndex());
    style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
    return style;
  }

  private static int columnWidth(String label) {
    return switch (label) {
      case "Applicant name", "Intake name", "Application route" -> 28 * 256;
      case "Email" -> 32 * 256;
      case "Programme choices", "Programmes", "O Level", "A Level", "Other qualifications" ->
          72 * 256;
      default -> 20 * 256;
    };
  }

  public static String spreadsheetSafe(String value) {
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
