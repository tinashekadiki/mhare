package zw.ac.uz.emhare.common.report;

import java.io.IOException;
import java.util.*;
import zw.ac.uz.emhare.common.report.ReportHeader.Signatory;

/** Measures and draws paper signing rows using the same column widths. @author Tinashe K */
final class ReportSignatureRows {
  private final List<String> labels;
  private final float[] edges;
  private final ReportPage page;
  private final List<Row> rows = new ArrayList<>();

  private record Row(List<List<String>> cells, float height) {}

  ReportSignatureRows(ReportPage page, List<Signatory> signers) throws IOException {
    this.page = page;
    boolean manual = signers.stream().allMatch(s -> s.name().isBlank() && s.office().isBlank());
    if (manual) {
      labels = List.of("", "Name", "Signature", "Date");
      edges = new float[] {0, .16f, .55f, .84f, 1};
    } else {
      labels = List.of("Role", "Name", "Designation", "Signature", "Date");
      edges = new float[] {0, .16f, .42f, .69f, .89f, 1};
    }
    for (var signer : signers) {
      var values =
          manual
              ? List.of(signer.role(), "", "", "")
              : List.of(signer.role(), signer.name(), signer.office(), "", "");
      var cells = new ArrayList<List<String>>();
      int lines = 1;
      for (int i = 0; i < values.size(); i++) {
        var cell = ReportPage.wrap(values.get(i), page.regular, 9, edge(i + 1) - edge(i) - 14);
        cells.add(cell);
        lines = Math.max(lines, cell.size());
      }
      rows.add(new Row(cells, Math.max(36, lines * 11 + 13)));
    }
  }

  private float edge(int index) {
    return ReportPage.LEFT + page.width * edges[index];
  }

  float space() {
    float height = rows.isEmpty() ? 0 : 32;
    for (var row : rows) height += row.height();
    return height;
  }

  void draw() throws IOException {
    float top = page.bottom - space() + 12;
    if (top < page.y) throw new IllegalArgumentException("Signatures exceed the printable area");
    page.rule(ReportPage.LEFT, top, page.right, top, ReportPage.RULE, .7f);
    for (int i = 0; i < labels.size(); i++)
      page.text(labels.get(i), edge(i), top + 14, page.bold, 8.5f, ReportPage.NAVY);
    top += 20;
    for (var row : rows) {
      for (int i = 0; i < row.cells().size(); i++) {
        var cell = row.cells().get(i);
        if (cell.getFirst().isEmpty()) {
          float line = top + row.height() - 6;
          page.rule(
              edge(i),
              line,
              edge(i + 1) - (i == labels.size() - 1 ? 0 : 14),
              line,
              ReportPage.MUTED,
              .55f);
        } else {
          float baseline = top + (row.height() - cell.size() * 11) / 2 + 9;
          for (String text : cell) {
            page.text(text, edge(i), baseline, page.regular, 9, ReportPage.INK);
            baseline += 11;
          }
        }
      }
      top += row.height();
    }
  }
}
