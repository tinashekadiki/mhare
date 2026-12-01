package zw.ac.uz.emhare.documentsreporting.document;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDDocumentInformation;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.springframework.stereotype.Component;
import zw.ac.uz.emhare.documentsreporting.document.infrastructure.persistence.model.GeneratedDocument;
import zw.ac.uz.emhare.documentsreporting.document.infrastructure.persistence.model.GeneratedDocument.RegistrationReportOutputFormat;

/** Renders immutable operational registration snapshots as PDF, CSV, or XLSX. @author Tinashe K */
@Component
public class RegistrationOperationalReportRenderer {
  private static final PDType1Font REGULAR = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
  private static final PDType1Font BOLD = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
  private static final Color UZ_GREEN = new Color(0, 91, 65);
  private static final DateTimeFormatter GENERATED_AT =
      DateTimeFormatter.ofPattern("dd MMM uuuu HH:mm z", Locale.ENGLISH)
          .withZone(ZoneId.of("Africa/Harare"));

  public RenderedDocument render(GeneratedDocument document) {
    if (document.getDocumentType() != GeneratedDocument.DocumentType.REGISTRATION_REPORT) {
      throw new IllegalArgumentException(
          "Only registration-report documents can use this renderer.");
    }
    return switch (document.getRegistrationReportOutputFormat()) {
      case PDF -> renderPdf(document);
      case CSV ->
          new RenderedDocument(
              renderCsv(document), RegistrationReportOutputFormat.CSV.contentType(), 1);
      case XLSX ->
          new RenderedDocument(
              renderXlsx(document), RegistrationReportOutputFormat.XLSX.contentType(), 1);
    };
  }

  private RenderedDocument renderPdf(GeneratedDocument document) {
    List<String> columns = document.getRegistrationReportColumns();
    List<Map<String, String>> rows = document.getRegistrationReportRows();
    PDRectangle pageSize = new PDRectangle(PDRectangle.A4.getHeight(), PDRectangle.A4.getWidth());
    float margin = 28;
    float headerHeight = 18;
    float rowHeight = 16;
    float tableTop = pageSize.getHeight() - 94;
    int rowsPerPage = Math.max(1, (int) ((tableTop - margin) / rowHeight) - 1);
    int pageCount = Math.max(1, (rows.size() + rowsPerPage - 1) / rowsPerPage);
    try (PDDocument pdf = new PDDocument();
        ByteArrayOutputStream output = new ByteArrayOutputStream()) {
      PDDocumentInformation information = new PDDocumentInformation();
      information.setTitle(reportTitle(document));
      information.setAuthor("Tinashe K");
      information.setSubject("University of Zimbabwe operational registration report");
      information.setKeywords(document.getDocumentNumber());
      pdf.setDocumentInformation(information);
      for (int pageIndex = 0; pageIndex < pageCount; pageIndex++) {
        PDPage page = new PDPage(pageSize);
        pdf.addPage(page);
        try (PDPageContentStream content = new PDPageContentStream(pdf, page)) {
          renderPdfHeader(content, document, pageSize, pageIndex + 1, pageCount);
          float tableWidth = pageSize.getWidth() - (margin * 2);
          float columnWidth = tableWidth / columns.size();
          float fontSize = Math.max(4.5f, Math.min(7.5f, columnWidth / 11f));
          fill(content, margin, tableTop - headerHeight, tableWidth, headerHeight, UZ_GREEN);
          for (int columnIndex = 0; columnIndex < columns.size(); columnIndex++) {
            float x = margin + (columnIndex * columnWidth);
            drawCellBorder(content, x, tableTop - headerHeight, columnWidth, headerHeight);
            text(
                content,
                BOLD,
                fontSize,
                x + 3,
                tableTop - 12,
                limited(label(columns.get(columnIndex)), columnWidth, fontSize));
          }
          int from = pageIndex * rowsPerPage;
          int to = Math.min(rows.size(), from + rowsPerPage);
          for (int rowIndex = from; rowIndex < to; rowIndex++) {
            float y = tableTop - headerHeight - ((rowIndex - from + 1) * rowHeight);
            if ((rowIndex - from) % 2 == 1) {
              fill(content, margin, y, tableWidth, rowHeight, new Color(241, 246, 244));
            }
            Map<String, String> row = rows.get(rowIndex);
            for (int columnIndex = 0; columnIndex < columns.size(); columnIndex++) {
              float x = margin + (columnIndex * columnWidth);
              drawCellBorder(content, x, y, columnWidth, rowHeight);
              text(
                  content,
                  REGULAR,
                  fontSize,
                  x + 3,
                  y + 5,
                  limited(value(row.get(columns.get(columnIndex))), columnWidth, fontSize));
            }
          }
          if (rows.isEmpty()) {
            text(content, REGULAR, 8, margin, tableTop - 38, "No records match this scope.");
          }
        }
      }
      pdf.save(output);
      return new RenderedDocument(
          output.toByteArray(), RegistrationReportOutputFormat.PDF.contentType(), pageCount);
    } catch (IOException exception) {
      throw new IllegalStateException("Registration report PDF could not be rendered.", exception);
    }
  }

  private void renderPdfHeader(
      PDPageContentStream content,
      GeneratedDocument document,
      PDRectangle pageSize,
      int pageNumber,
      int pageCount)
      throws IOException {
    content.setNonStrokingColor(UZ_GREEN);
    text(content, BOLD, 15, 28, pageSize.getHeight() - 30, "UNIVERSITY OF ZIMBABWE");
    content.setNonStrokingColor(Color.DARK_GRAY);
    text(content, BOLD, 11, 28, pageSize.getHeight() - 49, reportTitle(document));
    text(
        content,
        REGULAR,
        7,
        28,
        pageSize.getHeight() - 64,
        "Generated " + GENERATED_AT.format(document.getRequestedAt()));
    text(
        content,
        REGULAR,
        7,
        28,
        pageSize.getHeight() - 77,
        limited("Scope: " + document.getRegistrationReportScopeJson(), 120));
    text(
        content,
        REGULAR,
        7,
        pageSize.getWidth() - 104,
        pageSize.getHeight() - 64,
        "Page " + pageNumber + " of " + pageCount);
  }

  private byte[] renderCsv(GeneratedDocument document) {
    StringBuilder csv = new StringBuilder("\uFEFF");
    List<String> columns = document.getRegistrationReportColumns();
    appendCsvRow(csv, columns.stream().map(this::label).toList());
    for (Map<String, String> row : document.getRegistrationReportRows()) {
      appendCsvRow(csv, columns.stream().map(column -> value(row.get(column))).toList());
    }
    return csv.toString().getBytes(StandardCharsets.UTF_8);
  }

  private void appendCsvRow(StringBuilder csv, List<String> values) {
    for (int index = 0; index < values.size(); index++) {
      if (index > 0) csv.append(',');
      String value = protectSpreadsheetValue(values.get(index)).replace("\"", "\"\"");
      csv.append('"').append(value).append('"');
    }
    csv.append("\r\n");
  }

  private String protectSpreadsheetValue(String value) {
    if (value == null || value.isEmpty()) return "";
    return "=+-@".indexOf(value.charAt(0)) >= 0 ? "'" + value : value;
  }

  private byte[] renderXlsx(GeneratedDocument document) {
    try (ByteArrayOutputStream output = new ByteArrayOutputStream();
        ZipOutputStream zip = new ZipOutputStream(output, StandardCharsets.UTF_8)) {
      writeZipEntry(
          zip,
          "[Content_Types].xml",
          """
          <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
          <Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
            <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
            <Default Extension="xml" ContentType="application/xml"/>
            <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
            <Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
            <Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>
          </Types>
          """);
      writeZipEntry(
          zip,
          "_rels/.rels",
          """
          <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
          <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
            <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
          </Relationships>
          """);
      writeZipEntry(
          zip,
          "xl/workbook.xml",
          """
          <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
          <workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
            <sheets><sheet name="Registration report" sheetId="1" r:id="rId1"/></sheets>
          </workbook>
          """);
      writeZipEntry(
          zip,
          "xl/_rels/workbook.xml.rels",
          """
          <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
          <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
            <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
            <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>
          </Relationships>
          """);
      writeZipEntry(zip, "xl/styles.xml", xlsxStyles());
      writeZipEntry(zip, "xl/worksheets/sheet1.xml", xlsxSheet(document));
      zip.finish();
      return output.toByteArray();
    } catch (IOException exception) {
      throw new IllegalStateException("Registration report XLSX could not be rendered.", exception);
    }
  }

  private String xlsxStyles() {
    return """
        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
          <fonts count="2"><font><sz val="10"/><name val="Aptos"/></font><font><b/><color rgb="FFFFFFFF"/><sz val="10"/><name val="Aptos"/></font></fonts>
          <fills count="3"><fill><patternFill patternType="none"/></fill><fill><patternFill patternType="gray125"/></fill><fill><patternFill patternType="solid"><fgColor rgb="FF005B41"/><bgColor indexed="64"/></patternFill></fill></fills>
          <borders count="1"><border><left/><right/><top/><bottom/><diagonal/></border></borders>
          <cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>
          <cellXfs count="2"><xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/><xf numFmtId="0" fontId="1" fillId="2" borderId="0" xfId="0" applyFont="1" applyFill="1"/></cellXfs>
        </styleSheet>
        """;
  }

  private String xlsxSheet(GeneratedDocument document) {
    StringBuilder xml =
        new StringBuilder(
            "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                + "<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">"
                + "<sheetViews><sheetView workbookViewId=\"0\"><pane ySplit=\"1\" topLeftCell=\"A2\" activePane=\"bottomLeft\" state=\"frozen\"/></sheetView></sheetViews>"
                + "<sheetData>");
    List<String> columns = document.getRegistrationReportColumns();
    appendXlsxRow(xml, 1, columns.stream().map(this::label).toList(), true);
    int rowNumber = 2;
    for (Map<String, String> row : document.getRegistrationReportRows()) {
      appendXlsxRow(
          xml, rowNumber++, columns.stream().map(column -> value(row.get(column))).toList(), false);
    }
    xml.append("</sheetData><autoFilter ref=\"A1:")
        .append(cellReference(columns.size(), Math.max(1, rowNumber - 1)))
        .append("\"/></worksheet>");
    return xml.toString();
  }

  private void appendXlsxRow(
      StringBuilder xml, int rowNumber, List<String> values, boolean heading) {
    xml.append("<row r=\"").append(rowNumber).append("\">");
    for (int index = 0; index < values.size(); index++) {
      xml.append("<c r=\"")
          .append(cellReference(index + 1, rowNumber))
          .append("\" t=\"inlineStr\"");
      if (heading) xml.append(" s=\"1\"");
      xml.append("><is><t xml:space=\"preserve\">")
          .append(xml(values.get(index)))
          .append("</t></is></c>");
    }
    xml.append("</row>");
  }

  private String cellReference(int oneBasedColumn, int row) {
    StringBuilder column = new StringBuilder();
    int value = oneBasedColumn;
    while (value > 0) {
      value--;
      column.insert(0, (char) ('A' + (value % 26)));
      value /= 26;
    }
    return column + Integer.toString(row);
  }

  private void writeZipEntry(ZipOutputStream zip, String name, String value) throws IOException {
    zip.putNextEntry(new ZipEntry(name));
    zip.write(value.getBytes(StandardCharsets.UTF_8));
    zip.closeEntry();
  }

  private String xml(String value) {
    return value
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;");
  }

  private String reportTitle(GeneratedDocument document) {
    return label(document.getRegistrationReportType().name());
  }

  private String label(String value) {
    String normalized = value.replace('_', ' ').toLowerCase(Locale.ROOT);
    return normalized.substring(0, 1).toUpperCase(Locale.ROOT) + normalized.substring(1);
  }

  private String value(String value) {
    return value == null ? "" : value;
  }

  private String limited(String value, float availableWidth, float fontSize) {
    int maxCharacters = Math.max(1, (int) (availableWidth / Math.max(2.5f, fontSize * 0.52f)));
    return limited(value, maxCharacters);
  }

  private String limited(String value, int maxCharacters) {
    if (value == null) return "";
    if (value.length() <= maxCharacters) return value;
    if (maxCharacters <= 1) return value.substring(0, 1);
    if (maxCharacters <= 3) return value.substring(0, maxCharacters);
    return value.substring(0, maxCharacters - 3) + "...";
  }

  private void text(
      PDPageContentStream content, PDType1Font font, float fontSize, float x, float y, String value)
      throws IOException {
    content.beginText();
    content.setFont(font, fontSize);
    content.newLineAtOffset(x, y);
    content.showText(pdfSafe(font, value.replace('\n', ' ')));
    content.endText();
  }

  private String pdfSafe(PDType1Font font, String value) {
    StringBuilder safe = new StringBuilder(value.length());
    value
        .codePoints()
        .forEach(
            codePoint -> {
              String character = new String(Character.toChars(codePoint));
              try {
                font.encode(character);
                safe.append(character);
              } catch (IllegalArgumentException | IOException exception) {
                safe.append('?');
              }
            });
    return safe.toString();
  }

  private void fill(
      PDPageContentStream content, float x, float y, float width, float height, Color colour)
      throws IOException {
    content.setNonStrokingColor(colour);
    content.addRect(x, y, width, height);
    content.fill();
    content.setNonStrokingColor(Color.WHITE);
  }

  private void drawCellBorder(
      PDPageContentStream content, float x, float y, float width, float height) throws IOException {
    content.setStrokingColor(new Color(199, 211, 206));
    content.setLineWidth(0.4f);
    content.addRect(x, y, width, height);
    content.stroke();
  }

  public record RenderedDocument(byte[] content, String contentType, int pageCount) {
    public RenderedDocument {
      if (content == null || content.length == 0 || contentType == null || pageCount < 1) {
        throw new IllegalArgumentException("Rendered document content is incomplete.");
      }
    }
  }
}
