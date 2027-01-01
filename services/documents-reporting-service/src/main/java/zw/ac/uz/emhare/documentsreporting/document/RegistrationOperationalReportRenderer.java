package zw.ac.uz.emhare.documentsreporting.document;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.*;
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
    return render(document, document.getRegistrationReportOutputFormat());
  }

  public RenderedDocument render(
      GeneratedDocument document, RegistrationReportOutputFormat format) {
    return switch (format) {
      case PDF -> renderPdf(document);
      case CSV ->
          new RenderedDocument(
              renderCsv(document), RegistrationReportOutputFormat.CSV.contentType(), 1);
      case XLSX ->
          new RenderedDocument(
              renderXlsx(document), RegistrationReportOutputFormat.XLSX.contentType(), 1);
    };
  }

  private ReportHeader header(GeneratedDocument document) {
    var rows = document.getRegistrationReportRows();
    var scope = json.readTree(document.getRegistrationReportScopeJson());
    var filters = new ArrayList<Field>();
    addFilter(filters, scope, rows, "academicPeriodId", "Academic period", "Academic period");
    addFilter(filters, scope, rows, "programmeId", "Programme", "Programme code");
    addFilter(filters, scope, rows, "academicUnitId", "Unit tree", "Academic unit");
    addFilter(filters, scope, rows, "moduleId", "Module", "Module code");
    return ReportHeader.snapshot(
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
  }

  private RenderedDocument renderPdf(GeneratedDocument document) {
    var columns = document.getRegistrationReportColumns();
    var rows = document.getRegistrationReportRows();
    var header = header(document);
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
    var resolved = scope.path("labels").path(key);
    if (resolved.isString() && !resolved.asString().isBlank()) {
      fields.add(new Field(label, resolved.asString()));
      return;
    }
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
    var output = new ByteArrayOutputStream();
    var columns = document.getRegistrationReportColumns();
    try {
      zw.ac.uz.emhare.common.report.ReportWorkbook.write(
          header(document),
          "Report",
          columns.stream().map(this::label).toList(),
          () ->
              document.getRegistrationReportRows().stream()
                  .map(row -> columns.stream().map(column -> value(row.get(column))).toList())
                  .iterator(),
          output);
      return output.toByteArray();
    } catch (IOException exception) {
      throw new IllegalStateException("Cannot write the workbook.", exception);
    }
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
