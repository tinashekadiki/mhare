package zw.ac.uz.emhare.documentsreporting.document;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import zw.ac.uz.emhare.common.report.ReportHeader;
import zw.ac.uz.emhare.common.report.ReportHeader.*;
import zw.ac.uz.emhare.common.report.ReportPdf;
import zw.ac.uz.emhare.common.report.ReportSignatories;
import zw.ac.uz.emhare.documentsreporting.document.infrastructure.persistence.model.GeneratedDocument;
import zw.ac.uz.emhare.documentsreporting.document.infrastructure.persistence.model.GeneratedDocument.RegistrationReportOutputFormat;

/** Renders immutable operational registration snapshots as PDF, CSV, or XLSX. @author Tinashe K */
@Component
public class RegistrationOperationalReportRenderer {
  private final Clock clock;
  private final ObjectMapper json;
  private final Optional<ReportSignatories<GeneratedDocument>> signatories;

  public RegistrationOperationalReportRenderer(
      Clock clock, ObjectMapper json, Optional<ReportSignatories<GeneratedDocument>> signatories) {
    this.clock = clock;
    this.json = json;
    this.signatories = signatories;
  }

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
    var columns = document.getRegistrationReportColumns();
    var rows = document.getRegistrationReportRows();
    var scope = json.readTree(document.getRegistrationReportScopeJson());
    var filters = new ArrayList<Field>();
    addFilter(filters, scope, rows, "academicPeriodId", "Academic period", "Academic period");
    addFilter(filters, scope, rows, "programmeId", "Programme", "Programme code");
    addFilter(filters, scope, rows, "academicUnitId", "Academic unit", "Academic unit");
    addFilter(filters, scope, rows, "moduleId", "Module", "Module code");
    var header =
        ReportHeader.snapshot(
                reportTitle(document),
                Orientation.LANDSCAPE,
                document.getRequestedAt(),
                clock.instant(),
                filters)
            .withSignatories(
                signatories
                    .map(
                        policy ->
                            policy.resolve(
                                document.getRegistrationReportType().name(),
                                document.getRequestedAt(),
                                document))
                    .orElseGet(List::of));
    var output = new ByteArrayOutputStream();
    try {
      int pages =
          ReportPdf.write(
              header,
              output,
              pdf ->
                  pdf.table(
                      columns.stream()
                          .map(column -> new ReportPdf.Column(label(column), 1))
                          .toList(),
                      rows.stream()
                          .map(
                              row ->
                                  columns.stream().map(column -> value(row.get(column))).toList())
                          .toList(),
                      List.of()));
      return new RenderedDocument(
          output.toByteArray(), RegistrationReportOutputFormat.PDF.contentType(), pages);
    } catch (IOException exception) {
      throw new IllegalStateException("Registration report PDF could not be rendered.", exception);
    }
  }

  private static void addFilter(
      List<Field> fields,
      JsonNode scope,
      List<Map<String, String>> rows,
      String key,
      String label,
      String column) {
    var id = scope.path(key);
    if (!id.isString() || id.asString().isBlank()) return;
    var values =
        rows.stream()
            .map(row -> row.get(column))
            .filter(Objects::nonNull)
            .filter(value -> !value.isBlank())
            .distinct()
            .limit(2)
            .toList();
    fields.add(new Field(label, values.size() == 1 ? values.getFirst() : id.asString()));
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

  public record RenderedDocument(byte[] content, String contentType, int pageCount) {
    public RenderedDocument {
      if (content == null || content.length == 0 || contentType == null || pageCount < 1) {
        throw new IllegalArgumentException("Rendered document content is incomplete.");
      }
    }
  }
}
