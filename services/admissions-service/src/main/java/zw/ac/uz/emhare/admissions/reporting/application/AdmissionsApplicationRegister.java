package zw.ac.uz.emhare.admissions.reporting.application;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Stream;
import zw.ac.uz.emhare.admissions.reporting.infrastructure.persistence.AdmissionsDetailedExportRow;
import zw.ac.uz.emhare.common.report.ReportHeader.Field;
import zw.ac.uz.emhare.common.report.ReportPdf;
import zw.ac.uz.emhare.common.report.ReportPdf.Column;

/**
 * One application per row. Only show qualification levels represented in this export.
 *
 * @author Tinashe K
 */
final class AdmissionsApplicationRegister {
  private record RegisterColumn(
      String label, int weight, Function<AdmissionsDetailedExportRow, String> value) {}

  private static final DateTimeFormatter SUBMITTED_AT =
      DateTimeFormatter.ofPattern("d MMM uuuu\nHH:mm", Locale.ENGLISH)
          .withZone(ZoneId.of("Africa/Harare"));
  private final List<Field> filters;
  private final List<RegisterColumn> columns = new ArrayList<>();
  private final List<AdmissionsDetailedExportRow> rows;

  AdmissionsApplicationRegister(List<AdmissionsDetailedExportRow> records, List<Field> selected) {
    // The repository loads 100 rows at a time. Keep this bounded PDF snapshot for column selection.
    rows = List.copyOf(records);
    filters = new ArrayList<>(selected);
    columns.add(
        new RegisterColumn("Application no.", 80, AdmissionsDetailedExportRow::applicationNumber));
    columns.add(
        new RegisterColumn("Applicant", 137, AdmissionsApplicationRegister::personalDetails));
    scope("Intake", 66, row -> codeAndName(row.intakeCode(), row.intakeName()));
    scope("Route", 77, row -> codeAndName(row.applicationTypeCode(), row.applicationTypeName()));
    qualifications("O Level", 106, AdmissionsDetailedExportRow::oLevelResults);
    qualifications("A Level", 100, AdmissionsDetailedExportRow::aLevelResults);
    qualifications("Other qualifications", 122, AdmissionsDetailedExportRow::otherQualifications);
    columns.add(
        new RegisterColumn(
            "Points",
            40,
            row ->
                row.calculatedTotalPoints() == null
                    ? ""
                    : row.calculatedTotalPoints().stripTrailingZeros().toPlainString()));
    columns.add(
        new RegisterColumn(
            "Programme choices", 133, row -> text(row.programmeChoices()).replace(" | ", "\n")));
    columns.add(new RegisterColumn("Status", 72, row -> label(row.applicationStatus())));
    columns.add(new RegisterColumn("Payment", 56, row -> label(row.paymentStatus())));
    columns.add(
        new RegisterColumn(
            "Submitted (CAT)",
            72,
            row -> row.submittedAt() == null ? "" : SUBMITTED_AT.format(row.submittedAt())));
  }

  List<Field> filters() {
    return filters;
  }

  void draw(ReportPdf.Contents pdf) {
    pdf.table(
        columns.stream().map(column -> new Column(column.label(), column.weight())).toList(),
        rows.stream()
            .map(row -> columns.stream().map(column -> display(column.value().apply(row))).toList())
            .toList(),
        List.of());
  }

  private void qualifications(
      String title, int weight, Function<AdmissionsDetailedExportRow, String> value) {
    if (rows.stream().map(value).anyMatch(item -> !text(item).isBlank()))
      columns.add(new RegisterColumn(title, weight, value));
  }

  private void scope(
      String title, int weight, Function<AdmissionsDetailedExportRow, String> value) {
    var distinct = rows.stream().map(value).distinct().limit(2).toList();
    if (distinct.size() == 1 && !distinct.getFirst().isBlank()) {
      filters.removeIf(field -> field.label().equals(title));
      filters.add(new Field(title, distinct.getFirst().replace("\n", " · ")));
    } else if (distinct.size() > 1) columns.add(new RegisterColumn(title, weight, value));
  }

  private static String codeAndName(String code, String name) {
    if (text(code).isBlank()) return text(name);
    if (text(name).isBlank() || code.equals(name)) return code;
    return code + "\n" + name;
  }

  private static String personalDetails(AdmissionsDetailedExportRow row) {
    var category =
        String.join(
            " · ",
            Stream.of(row.applicantCategoryCode(), row.genderCode())
                .map(AdmissionsApplicationRegister::label)
                .filter(item -> !item.isBlank())
                .toList());
    return String.join(
        "\n",
        Stream.of(
                row.applicantName(),
                row.applicantNumber(),
                row.primaryEmail(),
                row.primaryPhone(),
                category)
            .map(AdmissionsApplicationRegister::text)
            .filter(value -> !value.isBlank())
            .toList());
  }

  private static String label(String code) {
    String value = text(code).toLowerCase(Locale.ROOT).replace('_', ' ');
    return value.isBlank() ? "" : Character.toUpperCase(value.charAt(0)) + value.substring(1);
  }

  private static String text(String value) {
    return Objects.requireNonNullElse(value, "").strip();
  }

  private static String display(String value) {
    return text(value).isBlank() ? "—" : value;
  }
}
