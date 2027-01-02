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

/** One row per application with its visible preferences in rank order. @author Tinashe K */
final class FacultySelectionPdf {
  record Preference(String faculty, String department, String code, String name, int rank) {
    String programme() {
      return code + " · " + name;
    }
  }

  record Row(
      String number,
      String applicant,
      String intake,
      List<Preference> preferences,
      String ordinary,
      String advanced,
      String other,
      String points) {
    List<String> programmeHeadings() {
      if (preferences.size() == 1)
        return List.of("Programme: " + preferences.getFirst().programme());
      return preferences.stream().map(item -> item.rank() + ". " + item.programme()).toList();
    }
  }

  private final List<Row> rows;
  private final List<Integer> ranks;
  private final List<Preference> preferences;
  private final List<Field> filters = new ArrayList<>();
  private final List<Column> columns = new ArrayList<>();
  private final List<Function<Row, String>> values = new ArrayList<>();
  private final String faculty;
  private final String department;
  private final String programme;

  FacultySelectionPdf(List<Row> rows, List<Integer> ranks) {
    this.rows = rows;
    this.ranks = ranks;
    preferences = rows.stream().flatMap(row -> row.preferences().stream()).toList();
    faculty = shared(Preference::faculty);
    department = shared(Preference::department);
    programme = shared(Preference::programme);
    if (faculty != null)
      filters.add(
          new Field(
              "Unit tree",
              department != null && !department.isBlank()
                  ? faculty + " > " + department
                  : faculty));
    if (programme != null) filters.add(new Field("Programme", programme));
    columns.add(new Column("No.", 30));
    boolean showRank =
        preferences.stream().map(Preference::rank).distinct().limit(2).count() > 1
            || ranks.size() > 1;
    column(
        "Applicant",
        190,
        row ->
            row.number()
                + "\n"
                + row.applicant()
                + (showRank && row.preferences().size() == 1
                    ? "\nRank " + row.preferences().getFirst().rank()
                    : ""));
    var intakes = rows.stream().map(Row::intake).distinct().limit(2).toList();
    if (intakes.size() == 1) filters.add(new Field("Intake", intakes.getFirst()));
    else column("Intake", 90, Row::intake);
    column("O Level", 200, Row::ordinary);
    column("A Level", 190, Row::advanced);
    if (rows.stream().anyMatch(row -> !row.other().isBlank()))
      column("Other qualifications", 150, Row::other);
    column("Points", 48, Row::points);
    column("Decision (Y/N)", 78, row -> "");
    filters.add(new Field("Choices", choices()));
  }

  private String choices() {
    var shown =
        ranks.isEmpty()
            ? preferences.stream().map(Preference::rank).distinct().sorted().toList()
            : ranks;
    return ranks.isEmpty() && shown.size() != 1
        ? "All"
        : String.join(", ", shown.stream().map(String::valueOf).toList());
  }

  private String shared(Function<Preference, String> value) {
    var distinct = preferences.stream().map(value).distinct().limit(2).toList();
    return distinct.size() == 1 ? distinct.getFirst() : null;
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
    if (programme != null)
      parts.add(preferences.getFirst().code() + " " + preferences.getFirst().name());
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

  ReportHeader header(Instant now) {
    return ReportHeader.snapshot(title(), Orientation.LANDSCAPE, now, now, filters);
  }

  byte[] render(Instant now, List<Signatory> signers) throws IOException {
    var header = header(now).withSignatories(signers);
    // Keep one table per programme. Concurrent choices share a heading so the application is
    // printed once.
    var groups = new LinkedHashMap<List<String>, List<List<String>>>();
    for (var row : rows) {
      var group = groups.computeIfAbsent(row.programmeHeadings(), key -> new ArrayList<>());
      var cells = new ArrayList<String>();
      cells.add(Integer.toString(group.size() + 1));
      for (var value : values) cells.add(value.apply(row));
      group.add(cells);
    }
    var output = new ReportOutput();
    ReportPdf.write(
        header,
        output,
        body -> {
          body.signatureRows();
          if (groups.isEmpty()) body.table(columns, List.of(), List.of());
          for (var group : groups.entrySet()) {
            body.table(
                programme == null ? group.getKey() : List.of(),
                columns,
                group.getValue(),
                List.of());
          }
        });
    return output.toByteArray();
  }
}
