package zw.ac.uz.emhare.admissions.reporting.application;

import java.io.IOException;
import java.util.*;
import zw.ac.uz.emhare.common.report.ReportHeader;
import zw.ac.uz.emhare.common.report.ReportHeader.Field;
import zw.ac.uz.emhare.common.report.ReportPdf;

/** Keeps admissions counting rules separate from report presentation. @author Tinashe K */
final class AdmissionsOperationalReportPdfRenderer {
  private static final Set<String> SUMMABLE_COLUMNS =
      Set.of(
          "applications",
          "applicants",
          "choices",
          "first",
          "second",
          "third",
          "female",
          "male",
          "otherGender",
          "offered",
          "accepted",
          "pending",
          "converted",
          "registered");

  private AdmissionsOperationalReportPdfRenderer() {}

  static byte[] render(AdmissionsOperationalReport report, ReportHeader header) throws IOException {
    var output = new ReportOutput();
    ReportPdf.write(
        header,
        output,
        pdf -> {
          pdf.summary(
              report.metrics().stream()
                  .filter(metric -> !"Report rows".equals(metric.label()))
                  .map(metric -> new Field(metric.label(), metric.value()))
                  .toList());
          if (!report.chart().isEmpty()) {
            pdf.chart(
                report.chart().getFirst().series(),
                report.chart().stream()
                    .limit(6)
                    .map(point -> new ReportPdf.Bar(point.label(), point.value()))
                    .toList());
          }
          for (String note : report.notes()) pdf.paragraph(note);
          var columns =
              report.columns().stream()
                  .map(field -> new ReportPdf.Column(field.label(), weight(field.key())))
                  .toList();
          pdf.table(columns, report.rows(), totals(report));
        });
    return output.toByteArray();
  }

  private static float weight(String key) {
    return switch (key) {
      case "subjects" -> 5.5f;
      case "manualDecision", "previous", "intake" -> 1.3f;
      case "programme", "programmes" -> 3.0f;
      case "academicUnit" -> 2.25f;
      case "applicant", "value" -> 2.0f;
      case "qualifications", "schools", "reason" -> 2.8f;
      case "applicationNumber", "applicantNumber", "fromIntake", "toIntake" -> 1.45f;
      case "paidOn", "paymentReference" -> 1.4f;
      case "scope", "dimension", "schedule", "movement", "register", "category" -> 1.55f;
      default -> 0.95f;
    };
  }

  private static List<String> totals(AdmissionsOperationalReport report) {
    if (report.rows().size() < 2 || report.columns().isEmpty()) return List.of();
    Map<Integer, String> totals = new HashMap<>();
    for (int column = 0; column < report.columns().size(); column++) {
      var field = report.columns().get(column);
      if (!SUMMABLE_COLUMNS.contains(field.key())) continue;
      long total = 0;
      boolean numeric = true;
      for (List<String> row : report.rows()) {
        try {
          total += Long.parseLong(row.get(column));
        } catch (NumberFormatException exception) {
          numeric = false;
          break;
        }
      }
      if (numeric) totals.put(column, Long.toString(total));
    }
    if (totals.isEmpty()) return List.of();

    var row = new ArrayList<>(Collections.nCopies(report.columns().size(), ""));
    totals.forEach(row::set);
    row.set(0, "TOTAL");
    return row;
  }
}
