package zw.ac.uz.emhare.common.report;

import static zw.ac.uz.emhare.common.report.ReportPage.*;

import java.awt.Color;
import java.io.*;
import java.util.*;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.font.PDFont;
import zw.ac.uz.emhare.common.report.ReportHeader.Field;

/**
 * Shared report writer. The caller owns the data, generation limits and output stream. @author
 * Tinashe K
 */
public final class ReportPdf {
  @FunctionalInterface
  private interface Section {
    void draw(ReportPdf writer) throws IOException;
  }

  /**
   * Plan the whole document before opening the first page, including summaries before a wide table.
   */
  public static final class Contents {
    private final List<Section> sections = new ArrayList<>();
    private final List<List<Column>> tables = new ArrayList<>();

    private boolean signatureRows;

    private Contents() {}

    /** Place each signer on a separate full-width line at the bottom of the final page. */
    public void signatureRows() {
      signatureRows = true;
    }

    public void summary(List<Field> fields) {
      sections.add(writer -> writer.summary(fields));
    }

    public void chart(String series, List<Bar> bars) {
      sections.add(writer -> writer.chart(series, bars));
    }

    public void paragraph(String value) {
      sections.add(writer -> writer.paragraph(value));
    }

    public void table(List<Column> columns, List<List<String>> rows, List<String> totals) {
      table(List.of(), columns, rows, totals);
    }

    /** Keep the captions with the first row and repeat them above continuation rows. */
    public void table(
        List<String> captions, List<Column> columns, List<List<String>> rows, List<String> totals) {
      tables.add(columns);
      sections.add(writer -> writer.table(captions, columns, rows, totals));
    }
  }

  public record Column(String label, float weight) {}

  public record Bar(String label, long value) {}

  private static final float PARAGRAPH_LEADING = 12, PARAGRAPH_GAP = 6;
  private static final java.util.regex.Pattern NUMBER =
      java.util.regex.Pattern.compile("-?[0-9,.]+%?");
  private final ReportPage page;

  private ReportPdf(ReportPage page) {
    this.page = page;
  }

  public static int write(
      ReportHeader header, OutputStream output, java.util.function.Consumer<Contents> body)
      throws IOException {
    Contents contents = new Contents();
    body.accept(contents);
    try (var document = new PDDocument();
        var page = new ReportPage(document, header, contents.tables, contents.signatureRows)) {
      var info = document.getDocumentInformation();
      info.setAuthor("Tinashe K");
      info.setTitle(header.title());
      info.setCreator("eMhare");
      page.next();
      var writer = new ReportPdf(page);
      for (var section : contents.sections) section.draw(writer);
      page.finish();
      document.save(output);
      return document.getNumberOfPages();
    }
  }

  private void summary(List<Field> metrics) throws IOException {
    if (!metrics.isEmpty()) {
      page.y -= 10;
      page.fields(metrics, page.right);
      page.y += 6;
    }
  }

  private void chart(String series, List<Bar> bars) throws IOException {
    long maximum = bars.stream().mapToLong(Bar::value).max().orElse(0);
    if (maximum <= 0) return;
    reserve(22 + bars.size() * 14);
    page.text(series, LEFT, page.y + 9, page.bold, 9, NAVY);
    page.y += 16;
    float labels = page.width * .32f;
    float scale = page.width - labels - 50;
    for (var bar : bars) {
      var name = wrap(bar.label(), page.regular, 8, labels - 8);
      reserve(name.size() * 11 + 3);
      page.fill(LEFT + labels, page.y + 2, scale, 6, TOTAL);
      page.fill(LEFT + labels, page.y + 2, scale * bar.value() / maximum, 6, NAVY);
      float barTop = page.y;
      for (String line : name) {
        page.text(line, LEFT, page.y + 8, page.regular, 8, MUTED);
        page.y += 11;
      }
      page.aligned(Long.toString(bar.value()), page.right, barTop + 8, page.bold, 8, INK);
      page.y += 3;
    }
    page.y += 6;
  }

  private void paragraph(String value) throws IOException {
    paragraph(wrap(value, page.regular, 8.5f, page.width));
  }

  private void paragraph(List<String> lines) throws IOException {
    for (String line : lines) {
      reserve(PARAGRAPH_LEADING);
      page.text(line, LEFT, page.y + 9, page.regular, 8.5f, MUTED);
      page.y += PARAGRAPH_LEADING;
    }
    page.y += PARAGRAPH_GAP;
  }

  private void reserve(float required) throws IOException {
    if (page.y + required > page.bottom) page.next();
  }

  private void table(
      List<String> captions, List<Column> columns, List<List<String>> rows, List<String> totals)
      throws IOException {
    if (rows.isEmpty()) {
      paragraph("No records match the selected filters.");
      return;
    }
    new Table(captions, columns).render(rows, totals);
  }

  private final class Table {
    private final float[] widths;
    private final float size, leading;
    private final Cells headings;
    private final List<List<String>> captions = new ArrayList<>();

    private record Cells(List<List<String>> values, int lines) {}

    Table(List<String> titles, List<Column> columns) throws IOException {
      for (String title : titles) captions.add(wrap(title, page.regular, 8.5f, page.width));
      double sum = columns.stream().mapToDouble(Column::weight).sum();
      widths = new float[columns.size()];
      for (int i = 0; i < widths.length; i++) {
        widths[i] = (float) (columns.get(i).weight() * page.width / sum);
        if (!(widths[i] >= 18)) throw new IllegalArgumentException("Report column is too narrow");
      }
      size = Math.clamp(page.width / columns.size() / 9.8f, 7.2f, 9.5f);
      // Borrow space from wide columns before breaking words in a narrow heading.
      float[] minimum = new float[widths.length];
      float deficit = 0, spare = 0;
      for (int i = 0; i < widths.length; i++) {
        for (String word : columns.get(i).label().split(" ")) {
          minimum[i] = Math.max(minimum[i], measure(word, page.bold, size) + 10.5f);
        }
        deficit += Math.max(0, minimum[i] - widths[i]);
        spare += Math.max(0, widths[i] - minimum[i]);
      }
      if (deficit > 0 && spare >= deficit) {
        for (int i = 0; i < widths.length; i++) {
          float gap = minimum[i] - widths[i];
          widths[i] += gap > 0 ? gap : gap * deficit / spare;
        }
      }
      leading = size + 2;
      headings = cells(columns.stream().map(Column::label).toList(), page.bold);
    }

    private Cells cells(List<String> values, PDFont font) throws IOException {
      var columns = new ArrayList<List<String>>();
      int lines = 1;
      for (int i = 0; i < widths.length; i++) {
        var wrapped = new ArrayList<String>();
        for (String item : values.get(i).split("\\R", -1)) {
          wrapped.addAll(wrap(item, font, size, widths[i] - 10));
        }
        columns.add(wrapped);
        lines = Math.max(lines, wrapped.size());
      }
      return new Cells(columns, lines);
    }

    private void render(List<List<String>> rows, List<String> totals) throws IOException {
      Cells total = totals.isEmpty() ? null : cells(totals, page.bold);
      float headHeight = height(headings.lines);
      for (var lines : captions) headHeight += lines.size() * PARAGRAPH_LEADING + PARAGRAPH_GAP;
      float lastSpace = page.signatureSpace() + (total == null ? 0 : height(total.lines));
      for (int index = 0; index < rows.size(); index++) {
        var row = cells(rows.get(index), page.regular);
        float extra = index == rows.size() - 1 ? lastSpace : 0;
        if (index == 0) {
          if (page.y > page.contentStart) reserve(headHeight + height(row.lines) + extra);
          header(headHeight);
        } else if (page.y + height(row.lines) + extra > page.bottom) {
          page.next();
          header(headHeight);
        }
        int offset = 0;
        while (offset < row.lines) {
          int available = (int) ((page.bottom - page.y - 9) / leading);
          if (available < 1)
            throw new IllegalArgumentException("Report heading leaves no room for data");
          int count = Math.min(available, row.lines - offset);
          if (extra > 0
              && count > 1
              && page.y + height(count) + extra > page.bottom
              && offset + count == row.lines) count--;
          draw(row, offset, count, page.regular, INK, index % 2 == 0 ? Color.WHITE : SHADE);
          offset += count;
          if (offset < row.lines) {
            page.next();
            header(headHeight);
          }
        }
      }
      if (total != null) {
        page.rule(LEFT, page.y, page.right, page.y, NAVY, 1);
        draw(total, 0, total.lines, page.bold, NAVY, TOTAL);
      }
    }

    private float height(int count) {
      return count * leading + 9;
    }

    private void header(float headHeight) throws IOException {
      if (page.y + headHeight + height(1) > page.bottom)
        throw new IllegalArgumentException("Report heading leaves no room for data");
      for (var lines : captions) paragraph(lines);
      draw(headings, 0, headings.lines, page.bold, Color.WHITE, NAVY);
    }

    private void draw(
        Cells cells, int offset, int count, PDFont font, Color color, Color background)
        throws IOException {
      float height = height(count);
      page.fill(LEFT, page.y, page.width, height, background);
      float x = LEFT;
      for (int i = 0; i < widths.length; i++) {
        var values = cells.values.get(i);
        // Carry the row identifier onto continuation pages of an unusually tall record.
        int start = i == 0 && offset >= values.size() ? 0 : offset;
        for (int j = start; j < Math.min(values.size(), start + count); j++) {
          float baseline = page.y + size + 4 + (j - start) * leading;
          String value = values.get(j);
          if (values.size() == 1 && NUMBER.matcher(value).matches()) {
            page.aligned(value, x + widths[i] - 5, baseline, font, size, color);
          } else page.text(value, x + 5, baseline, font, size, color);
        }
        x += widths[i];
        if (i + 1 < widths.length)
          page.rule(
              x, page.y, x, page.y + height, background == NAVY ? new Color(0x526B9F) : RULE, .35f);
      }
      page.y += height;
      page.rule(LEFT, page.y, page.right, page.y, RULE, .4f);
    }
  }
}
