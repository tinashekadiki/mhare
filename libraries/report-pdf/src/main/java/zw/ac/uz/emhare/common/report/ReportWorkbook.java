package zw.ac.uz.emhare.common.report;

import static zw.ac.uz.emhare.common.report.ReportPage.*;

import java.io.*;
import java.util.*;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.util.Units;
import org.apache.poi.xssf.streaming.SXSSFSheet;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.apache.poi.xssf.usermodel.*;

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
      sheet.setColumnWidth(0, Math.max(sheet.getColumnWidth(0), 42 * 256));
      // Build just the masthead in memory so POI measures the actual row heights for its
      // drawing transforms. All subsequent rows still stream through SXSSF.
      masthead(workbook.getXSSFWorkbook().getSheetAt(0), report, last);
      sheet.getFooter().setLeft("Generated " + TIMESTAMP.format(report.generatedAt()));
      int headings = 3;
      for (var field : report.filters())
        band(sheet, headings++, last, field.label() + "    " + field.value());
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
      sheet.setActiveCell(new org.apache.poi.ss.util.CellAddress(headings + 1, 0));
      if (!headers.isEmpty())
        sheet.setAutoFilter(new CellRangeAddress(headings, index, 0, headers.size() - 1));
      // The panel belongs to the printed report, never to the sortable or repeating range.
      if (!report.signatories().isEmpty()) signaturePanel(sheet, index + 2, report.signatories());
      sheet.setRepeatingRows(new CellRangeAddress(0, headings, -1, -1));
      sheet
          .getPrintSetup()
          .setLandscape(report.orientation() == ReportHeader.Orientation.LANDSCAPE);
      sheet.getPrintSetup().setPaperSize(PrintSetup.A4_PAPERSIZE);
      sheet.setFitToPage(true);
      sheet.getPrintSetup().setFitWidth((short) 1);
      sheet.getPrintSetup().setFitHeight((short) 0);
      sheet.getFooter().setRight("eMhare    Page &P of &N");
      workbook.write(output);
    }
  }

  private static XSSFFont font(XSSFWorkbook book, java.awt.Color color, int size) {
    var font = book.createFont();
    font.setFontName("Arial");
    font.setBold(true);
    font.setFontHeightInPoints((short) size);
    font.setColor(new XSSFColor(color, null));
    return font;
  }

  private static void masthead(XSSFSheet sheet, ReportHeader report, int last) throws IOException {
    sheet.setDisplayGridlines(false);
    var book = sheet.getWorkbook();
    var titleStyle = book.createCellStyle();
    titleStyle.setFont(font(book, INK, 18));
    titleStyle.setAlignment(HorizontalAlignment.RIGHT);
    titleStyle.setVerticalAlignment(VerticalAlignment.BOTTOM);
    titleStyle.setWrapText(true);
    // Keep the title within the first screen even on registers with many wide columns.
    int width = 0, titleEnd = 0;
    while (titleEnd < last && width < 100) width += sheet.getColumnWidth(++titleEnd) / 256;
    int lines = Math.ceilDiv(report.title().length(), width * 2 / 5);
    var title = sheet.createRow(0);
    title.setHeightInPoints(18 + lines * 23);
    var heading = title.createCell(1);
    heading.setCellStyle(titleStyle);
    heading.setCellValue(report.title());
    sheet.addMergedRegion(new CellRangeAddress(0, 0, 1, titleEnd));

    var period = sheet.createRow(1);
    period.setHeightInPoints(29);
    var date = period.createCell(1);
    var periodStyle = book.createCellStyle();
    periodStyle.setAlignment(HorizontalAlignment.RIGHT);
    periodStyle.setVerticalAlignment(VerticalAlignment.CENTER);
    date.setCellStyle(periodStyle);
    var value = new XSSFRichTextString();
    value.append(report.period().label() + "    ", font(book, MUTED, 8));
    value.append(report.period().value(), font(book, NAVY, 12));
    date.setCellValue(value);
    sheet.addMergedRegion(new CellRangeAddress(1, 1, 1, titleEnd));
    sheet.addMergedRegion(new CellRangeAddress(0, 1, 0, 0));

    var rule = sheet.createRow(2);
    rule.setHeightInPoints(12);
    var navy = book.createCellStyle();
    navy.setBorderTop(BorderStyle.MEDIUM);
    navy.setTopBorderColor(new XSSFColor(NAVY, null));
    for (int i = 0; i <= last; i++) rule.createCell(i).setCellStyle(navy);

    double center = (title.getHeightInPoints() + period.getHeightInPoints()) / 2;
    var drawing = sheet.createDrawingPatriarch();
    double right = logo(sheet, drawing, WORDMARK, 8, center, WORDMARK_HEIGHT * FIRST_PAGE_SCALE);
    double divider = right + DIVIDER_OFFSET * FIRST_PAGE_SCALE;
    rectangle(
        drawing,
        anchor(
            sheet, divider, center, FIRST_PAGE_SCALE, 2 * DIVIDER_HALF_HEIGHT * FIRST_PAGE_SCALE),
        BRAND_DIVIDER);
    logo(
        sheet,
        drawing,
        CREST,
        divider + CREST_OFFSET * FIRST_PAGE_SCALE,
        center,
        CREST_HEIGHT * FIRST_PAGE_SCALE);
    rectangle(drawing, anchor(sheet, 0, 2 * center + 1, 51, 2), GOLD);
  }

  private static void rectangle(
      XSSFDrawing drawing, XSSFClientAnchor position, java.awt.Color color) {
    var shape = drawing.createSimpleShape(position);
    shape.setShapeType(ShapeTypes.RECT);
    shape.setLineStyleColor(color.getRed(), color.getGreen(), color.getBlue());
    shape.setFillColor(color.getRed(), color.getGreen(), color.getBlue());
    shape.setLineWidth(0);
  }

  private static double logo(
      XSSFSheet sheet,
      XSSFDrawing drawing,
      String resource,
      double left,
      double center,
      double height)
      throws IOException {
    byte[] bytes;
    try (var input = ReportWorkbook.class.getResourceAsStream("/report/" + resource)) {
      bytes = input.readAllBytes();
    }
    var size =
        org.apache.poi.ss.util.ImageUtils.getImageDimension(
            new ByteArrayInputStream(bytes), Workbook.PICTURE_TYPE_PNG);
    double width = height * size.getWidth() / size.getHeight();
    drawing.createPicture(
        anchor(sheet, left, center, width, height),
        sheet.getWorkbook().addPicture(bytes, Workbook.PICTURE_TYPE_PNG));
    return left + width;
  }

  private static XSSFClientAnchor anchor(
      Sheet sheet, double left, double center, double width, double height) {
    var anchor = new XSSFClientAnchor();
    anchor.setAnchorType(ClientAnchor.AnchorType.MOVE_DONT_RESIZE);
    anchor.setDx1(Units.toEMU(left));
    anchor.setDx2(Units.toEMU(left + width));
    double top = center - height / 2, bottom = center + height / 2;
    int first = 0, last = 0;
    while (top >= sheet.getRow(first).getHeightInPoints())
      top -= sheet.getRow(first++).getHeightInPoints();
    while (bottom >= sheet.getRow(last).getHeightInPoints())
      bottom -= sheet.getRow(last++).getHeightInPoints();
    anchor.setRow1(first);
    anchor.setDy1(Units.toEMU(top));
    anchor.setRow2(last);
    anchor.setDy2(Units.toEMU(bottom));
    return anchor;
  }

  private static void band(Sheet sheet, int index, int last, String value) {
    var book = sheet.getWorkbook();
    var style = book.createCellStyle();
    style.setFont(font(((SXSSFWorkbook) book).getXSSFWorkbook(), INK, 11));
    style.setWrapText(true);
    style.setVerticalAlignment(VerticalAlignment.CENTER);
    var row = sheet.createRow(index);
    row.setHeightInPoints(24 * Math.ceilDiv(Math.max(1, value.length()), (last + 1) * 17));
    var cell = row.createCell(0);
    cell.setCellStyle(style);
    cell.setCellValue(value);
    sheet.addMergedRegion(new CellRangeAddress(index, index, 0, last));
  }

  private static void signaturePanel(
      SXSSFSheet sheet, int firstRow, List<ReportHeader.Signatory> signers) {
    var book = sheet.getWorkbook().getXSSFWorkbook();
    boolean manual = ReportSignatureRows.manual(signers);
    // Reserve five worksheet columns. The manual Name field also uses the designation space.
    for (int i = 1; i < 5; i++)
      sheet.setColumnWidth(i, Math.max(sheet.getColumnWidth(i), 20 * 256));
    var labels = book.createCellStyle();
    labels.setFont(font(book, NAVY, 11));
    labels.setVerticalAlignment(VerticalAlignment.CENTER);
    labels.setBorderTop(BorderStyle.THIN);
    labels.setTopBorderColor(new XSSFColor(RULE, null));

    var details = book.createCellStyle();
    details.setWrapText(true);
    details.setVerticalAlignment(VerticalAlignment.CENTER);
    var writingLine = book.createCellStyle();
    writingLine.cloneStyleFrom(details);
    writingLine.setBorderBottom(BorderStyle.THIN);
    writingLine.setBottomBorderColor(new XSSFColor(MUTED, null));
    writingLine.setBorderLeft(BorderStyle.THIN);
    writingLine.setLeftBorderColor(new XSSFColor(RULE, null));

    var rows = new ArrayList<List<String>>();
    rows.add(ReportSignatureRows.headings(manual));
    for (var signer : signers) rows.add(ReportSignatureRows.fields(signer, manual));
    for (int i = 0; i < rows.size(); i++) {
      var row = sheet.createRow(firstRow + i);
      row.setHeightInPoints(i == 0 ? 24 : 42);
      var fields = rows.get(i);
      int column = 0;
      for (int field = 0; field < fields.size(); field++) {
        var value = fields.get(field);
        var style = i == 0 ? labels : value.isBlank() ? writingLine : details;
        var cell = row.createCell(column++);
        cell.setCellStyle(style);
        cell.setCellValue(spreadsheetSafe(value));
        if (manual && field == 1) {
          row.createCell(column++).setCellStyle(style);
          sheet.addMergedRegion(new CellRangeAddress(row.getRowNum(), row.getRowNum(), 1, 2));
        }
      }
    }
  }

  private static CellStyle headerStyle(Workbook workbook) {
    Font font = workbook.createFont();
    font.setBold(true);
    font.setColor(IndexedColors.WHITE.getIndex());
    CellStyle style = workbook.createCellStyle();
    style.setFont(font);
    style.setWrapText(true);
    style.setFillForegroundColor(new XSSFColor(NAVY, null));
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
