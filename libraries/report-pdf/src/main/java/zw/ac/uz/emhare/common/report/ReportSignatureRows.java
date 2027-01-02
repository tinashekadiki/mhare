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

  private record Row(List<List<String>> cells, float minimumHeight) {
    float height(boolean compact) {
      return Math.max(compact ? 28 : 36, minimumHeight);
    }
  }

  static boolean manual(List<Signatory> signers) {
    return signers.stream().allMatch(s -> s.name().isBlank() && s.office().isBlank());
  }

  static List<String> headings(boolean manual) {
    return manual
        ? List.of("", "Name", "Signature", "Date")
        : List.of("Role", "Name", "Designation", "Signature", "Date");
  }

  static List<String> fields(Signatory signer, boolean manual) {
    return manual
        ? List.of(signer.role(), "", "", "")
        : List.of(signer.role(), signer.name(), signer.office(), "", "");
  }

  ReportSignatureRows(ReportPage page, List<Signatory> signers) throws IOException {
    this.page = page;
    boolean manual = manual(signers);
    labels = headings(manual);
    edges =
        manual ? new float[] {0, .16f, .55f, .84f, 1} : new float[] {0, .16f, .42f, .69f, .89f, 1};
    for (var signer : signers) {
      var values = fields(signer, manual);
      var cells = new ArrayList<List<String>>();
      int lines = 1;
      for (int i = 0; i < values.size(); i++) {
        var cell = ReportPage.wrap(values.get(i), page.regular, 9, edge(i + 1) - edge(i) - 14);
        cells.add(cell);
        lines = Math.max(lines, cell.size());
      }
      rows.add(new Row(cells, lines * 11 + 13));
    }
  }

  private float edge(int index) {
    return ReportPage.LEFT + page.width * edges[index];
  }

  float space() {
    return space(true);
  }

  // Reserve a full writing line and all wrapped text. Use the roomier layout whenever it fits.
  private float space(boolean compact) {
    float height = rows.isEmpty() ? 0 : (compact ? 28 : 32);
    for (var row : rows) height += row.height(compact);
    return height;
  }

  void draw() throws IOException {
    boolean compact = page.y + space(false) > page.bottom;
    float top = page.bottom - space(compact) + (compact ? 8 : 12);
    if (top < page.y) throw new IllegalArgumentException("Signatures exceed the printable area");
    page.rule(ReportPage.LEFT, top, page.right, top, ReportPage.RULE, .7f);
    for (int i = 0; i < labels.size(); i++)
      page.text(labels.get(i), edge(i), top + 14, page.bold, 8.5f, ReportPage.NAVY);
    top += 20;
    for (var row : rows) {
      for (int i = 0; i < row.cells().size(); i++) {
        var cell = row.cells().get(i);
        if (cell.getFirst().isEmpty()) {
          float line = top + row.height(compact) - 6;
          page.rule(
              edge(i),
              line,
              edge(i + 1) - (i == labels.size() - 1 ? 0 : 14),
              line,
              ReportPage.MUTED,
              .55f);
        } else {
          float baseline = top + (row.height(compact) - cell.size() * 11) / 2 + 9;
          for (String text : cell) {
            page.text(text, edge(i), baseline, page.regular, 9, ReportPage.INK);
            baseline += 11;
          }
        }
      }
      top += row.height(compact);
    }
  }
}
