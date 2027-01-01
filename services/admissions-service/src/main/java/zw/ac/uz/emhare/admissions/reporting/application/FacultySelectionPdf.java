package zw.ac.uz.emhare.admissions.reporting.application;

import java.io.IOException;
import java.text.Normalizer;
import java.time.Instant;
import java.util.*;
import java.util.function.Function;
import zw.ac.uz.emhare.common.report.ReportHeader;
import zw.ac.uz.emhare.common.report.ReportHeader.*;
import zw.ac.uz.emhare.common.report.ReportPdf;
import zw.ac.uz.emhare.common.report.ReportPdf.Column;

/**
 * One decision per applicant. The faculty, department, programme and chosen preferences are printed
 * once in the header; a list spanning several programmes gets one table per programme.
 *
 * @author Tinashe K
 */
final class FacultySelectionPdf {
  record Row(
      int sequence,
      String number,
      String applicant,
      String intake,
      String faculty,
      String department,
      String programme,
      String programmeCode,
      int rank,
      String ordinary,
      String advanced,
      String other,
      String points) {}

  private final List<Row> rows;
  private final List<Integer> ranks;
  private final List<Field> filters = new ArrayList<>();
  private final List<Column> columns = new ArrayList<>();
  private final List<Function<Row, String>> values = new ArrayList<>();
  private final String faculty;
  private final String department;
  private final String programme;

  FacultySelectionPdf(List<Row> rows, List<Integer> ranks) {
    this.rows = rows;
    this.ranks = ranks;
    faculty = single(Row::faculty);
    department = single(Row::department);
    programme = single(Row::programme);
    if (faculty != null) filters.add(new Field("Faculty", faculty));
    if (department != null && !department.isBlank())
      filters.add(new Field("Department", department));
    if (programme != null) filters.add(new Field("Programme", programme));
    column("No.", 30, row -> Integer.toString(row.sequence()));
    column("Applicant", 190, row -> row.number() + "\n" + row.applicant());
    scope("Intake", 90, Row::intake);
    column("O Level", 200, Row::ordinary);
    column("A Level", 190, Row::advanced);
    if (rows.stream().anyMatch(row -> !row.other().isBlank()))
      column("Other qualifications", 150, Row::other);
    column("Points", 48, Row::points);
    column("Decision (Y/N)", 78, row -> "");
    filters.add(new Field("Choices", choices()));
  }

  private String choices() {
    var shown = ranks.isEmpty() ? rows.stream().map(Row::rank).distinct().sorted().toList() : ranks;
    return ranks.isEmpty() && shown.size() != 1
        ? "All"
        : String.join(", ", shown.stream().map(String::valueOf).toList());
  }

  private String single(Function<Row, String> value) {
    var distinct = rows.stream().map(value).distinct().limit(2).toList();
    return distinct.size() == 1 ? distinct.getFirst() : null;
  }

  private void scope(String label, int width, Function<Row, String> value) {
    var distinct = single(value);
    if (distinct != null) filters.add(new Field(label, distinct));
    else column(label, width, value);
  }

  private void column(String label, int width, Function<Row, String> value) {
    columns.add(new Column(label, width));
    values.add(value);
  }

  String title() {
    return programme == null ? "Faculty selection list" : "Faculty selection list: " + programme;
  }

  /** Names the programme, department and faculty the list was downloaded for. */
  String fileName() {
    var parts = new ArrayList<String>();
    parts.add("Faculty selection");
    if (programme != null) parts.add(single(Row::programmeCode) + " " + programmeName());
    if (department != null && !department.isBlank()) parts.add(department);
    if (faculty != null) parts.add(faculty);
    if (!ranks.isEmpty())
      parts.add("Choice " + String.join("-", ranks.stream().map(String::valueOf).toList()));
    var name =
        Normalizer.normalize(String.join(" - ", parts), Normalizer.Form.NFKD)
            .replaceAll("\\p{M}", "")
            .replaceAll("[^A-Za-z0-9 ._-]", "")
            .replaceAll("\\s+", " ")
            .strip();
    if (name.length() > 180) name = name.substring(0, 180).strip();
    return name + ".pdf";
  }

  private String programmeName() {
    var code = single(Row::programmeCode);
    return programme.startsWith(code + " · ") ? programme.substring(code.length() + 3) : programme;
  }

  byte[] render(Instant now, List<Signatory> signers) throws IOException {
    var header =
        ReportHeader.snapshot(title(), Orientation.LANDSCAPE, now, now, filters)
            .withSignatories(signers);
    var groups = new LinkedHashMap<String, List<List<String>>>();
    for (var row : rows)
      groups
          .computeIfAbsent(row.programme(), key -> new ArrayList<>())
          .add(values.stream().map(f -> f.apply(row)).toList());
    var output = new ReportOutput();
    ReportPdf.write(
        header,
        output,
        body -> {
          body.signatureRows();
          if (groups.isEmpty()) body.table(columns, List.of(), List.of());
          for (var group : groups.entrySet()) {
            if (programme == null) body.paragraph("Programme: " + group.getKey());
            body.table(columns, group.getValue(), List.of());
          }
        });
    return output.toByteArray();
  }
}
