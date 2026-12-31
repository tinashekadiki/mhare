package zw.ac.uz.emhare.admissions.reporting.application;

import java.io.IOException;
import java.time.Instant;
import java.util.*;
import java.util.function.Function;
import zw.ac.uz.emhare.common.report.ReportHeader;
import zw.ac.uz.emhare.common.report.ReportHeader.*;
import zw.ac.uz.emhare.common.report.ReportPdf;
import zw.ac.uz.emhare.common.report.ReportPdf.Column;

/** One decision per applicant, with shared scope printed once per page. @author Tinashe K */
final class FacultySelectionPdf {
  record Row(
      int sequence,
      String number,
      String applicant,
      String intake,
      String unit,
      String programme,
      int rank,
      String ordinary,
      String advanced,
      String other,
      String points) {
    String choice() {
      return switch (rank) {
        case 1 -> "1";
        case 2 -> "2\nChoice 1 rejected";
        default -> rank + "\nChoices 1 to " + (rank - 1) + " rejected";
      };
    }
  }

  private final List<Row> rows;
  private final List<Field> filters = new ArrayList<>();
  private final List<Column> columns = new ArrayList<>();
  private final List<Function<Row, String>> values = new ArrayList<>();

  FacultySelectionPdf(List<Row> rows) {
    this.rows = rows;
    column("No.", 30, row -> Integer.toString(row.sequence()));
    column("Applicant", 156, row -> row.number() + "\n" + row.applicant());
    scope("Intake", 80, Row::intake);
    column("Academic unit / Programme", 170, row -> row.unit() + "\n" + row.programme());
    column("Choice", rows.stream().anyMatch(r -> r.rank() > 1) ? 88 : 48, Row::choice);
    column("O Level", 156, Row::ordinary);
    column("A Level", 148, Row::advanced);
    if (rows.stream().anyMatch(row -> !row.other().isBlank()))
      column("Other qualifications", 123, Row::other);
    column("Points", 48, Row::points);
    column("Decision (Y/N)", 78, row -> "");
  }

  private void scope(String label, int width, Function<Row, String> value) {
    var distinct = rows.stream().map(value).distinct().limit(2).toList();
    if (distinct.size() == 1) filters.add(new Field(label, distinct.getFirst()));
    else column(label, width, value);
  }

  private void column(String label, int width, Function<Row, String> value) {
    columns.add(new Column(label, width));
    values.add(value);
  }

  byte[] render(Instant now, List<Signatory> signers) throws IOException {
    var header =
        ReportHeader.snapshot("Faculty selection list", Orientation.LANDSCAPE, now, now, filters)
            .withSignatories(signers);
    var data = rows.stream().map(row -> values.stream().map(f -> f.apply(row)).toList()).toList();
    var output = new ReportOutput();
    ReportPdf.write(
        header,
        output,
        body -> {
          body.signatureRows();
          body.table(columns, data, List.of());
        });
    return output.toByteArray();
  }
}
