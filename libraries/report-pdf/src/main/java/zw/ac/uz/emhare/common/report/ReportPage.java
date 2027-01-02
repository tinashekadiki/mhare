package zw.ac.uz.emhare.common.report;

import java.awt.Color;
import java.io.IOException;
import java.time.format.DateTimeFormatter;
import java.util.*;
import org.apache.pdfbox.pdmodel.*;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.*;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import zw.ac.uz.emhare.common.report.ReportHeader.*;

/**
 * Draws page furniture in points from the top left. Images are embedded once per PDF. @author
 * Tinashe K
 */
final class ReportPage implements AutoCloseable {
  static final Color NAVY = new Color(0x001F6E),
      GOLD = new Color(0xCB920E),
      INK = new Color(0x16283D),
      MUTED = new Color(0x485E74),
      RULE = new Color(0xCCD5E0),
      SHADE = new Color(0xF5F8FC),
      TOTAL = new Color(0xE6EDF7);
  static final float LEFT = 36;
  static final DateTimeFormatter TIMESTAMP =
      DateTimeFormatter.ofPattern("d MMM uuuu, HH:mm 'CAT'", Locale.ENGLISH)
          .withZone(ReportHeader.HARARE);
  final PDFont regular = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
  final PDFont bold = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
  static final float FIRST_PAGE_SCALE = .62f,
      WORDMARK_HEIGHT = 54,
      CREST_HEIGHT = 88,
      DIVIDER_OFFSET = 15,
      DIVIDER_HALF_HEIGHT = 25,
      CREST_OFFSET = 16;
  static final String WORDMARK = "emhare-wordmark-blue-gold.png",
      CREST = "university-of-zimbabwe-logo.png";
  static final Color BRAND_DIVIDER = new Color(0xACB4C3);
  private final PDDocument document;
  private final ReportHeader header;
  private final ReportSignatureRows signatureRows;
  private final PDRectangle size;
  private final PDImageXObject crest, wordmark;
  final float right, width, bottom;
  private PDPageContentStream stream;
  float y, contentStart;

  ReportPage(
      PDDocument document,
      ReportHeader header,
      List<List<ReportPdf.Column>> tables,
      boolean useSignatureRows)
      throws IOException {
    this.document = document;
    this.header = header;
    size =
        header.orientation() == Orientation.PORTRAIT && fitsPortrait(tables)
            ? PDRectangle.A4
            : new PDRectangle(PDRectangle.A4.getHeight(), PDRectangle.A4.getWidth());
    right = size.getWidth() - LEFT;
    width = right - LEFT;
    bottom = size.getHeight() - 62;
    signatureRows = useSignatureRows ? new ReportSignatureRows(this, header.signatories()) : null;
    crest = image(CREST);
    wordmark = image(WORDMARK);
  }

  // Allow space for headings and a readable minimum cell width before wrapping long data.
  private boolean fitsPortrait(List<List<ReportPdf.Column>> tables) throws IOException {
    for (var columns : tables) {
      float needed = 0;
      for (var column : columns) {
        needed += Math.max(56, measure(column.label(), bold, 8.5f) + 10);
      }
      if (needed > PDRectangle.A4.getWidth() - 2 * LEFT) return false;
    }
    return true;
  }

  private PDImageXObject image(String file) throws IOException {
    try (var resource = ReportPage.class.getResourceAsStream("/report/" + file)) {
      return PDImageXObject.createFromByteArray(
          document, Objects.requireNonNull(resource, file).readAllBytes(), file);
    }
  }

  void next() throws IOException {
    close();
    boolean continued = document.getNumberOfPages() > 0;
    var page = new PDPage(size);
    document.addPage(page);
    stream = new PDPageContentStream(document, page);
    float top = size == PDRectangle.A4 ? 32 : 24;
    float side = continued ? 35 : 51;
    float logoEnd = drawHeaderLogos(top + side / 2, continued ? .45f : FIRST_PAGE_SCALE);
    float titleSize = continued ? 16 : 18;
    float baseline = top + (continued ? 14 : 22);
    for (String line : wrap(header.title(), bold, titleSize, right - logoEnd - 16)) {
      aligned(line, right, baseline, bold, titleSize, INK);
      baseline += titleSize + 2;
    }
    var period = header.period();
    float valueWidth = measure(period.value(), bold, 11.5f);
    aligned(period.label(), right - valueWidth - 8, baseline, bold, 8, MUTED);
    aligned(period.value(), right, baseline, bold, 11.5f, NAVY);
    y = Math.max(top + side + 11, baseline + 12);
    rule(LEFT, y, LEFT + side, y, GOLD, 2);
    rule(LEFT + side, y, right, y, NAVY, 1.25f);
    if (continued) aligned("Continued", right, y + 18, bold, 9, MUTED);
    if (continued || !header.filters().isEmpty()) {
      fields(header.filters(), continued ? right - 65 : right);
      rule(LEFT, y, right, y, RULE, .5f);
    }
    y += 15;
    contentStart = y;
    if (y + 100 > bottom)
      throw new IllegalArgumentException("Report heading exceeds printable area");
  }

  // Scale the public masthead as a unit, including its gaps and divider.
  private float drawHeaderLogos(float center, float scale) throws IOException {
    float wordmarkHeight = WORDMARK_HEIGHT * scale;
    float wordmarkWidth = wordmarkHeight * wordmark.getWidth() / wordmark.getHeight();
    float divider = LEFT + wordmarkWidth + DIVIDER_OFFSET * scale;
    float crestLeft = divider + CREST_OFFSET * scale;
    float crestHeight = CREST_HEIGHT * scale;
    float crestWidth = crestHeight * crest.getWidth() / crest.getHeight();
    float centerY = size.getHeight() - center;
    stream.drawImage(wordmark, LEFT, centerY - wordmarkHeight / 2, wordmarkWidth, wordmarkHeight);
    rule(
        divider,
        center - DIVIDER_HALF_HEIGHT * scale,
        divider,
        center + DIVIDER_HALF_HEIGHT * scale,
        BRAND_DIVIDER,
        scale);

    // Replace just the raster caption with searchable text in the same position.
    stream.saveGraphicsState();
    stream.addRect(crestLeft, centerY - crestHeight * .33f, crestWidth, crestHeight);
    stream.clip();
    stream.drawImage(crest, crestLeft, centerY - crestHeight / 2, crestWidth, crestHeight);
    stream.restoreGraphicsState();
    String caption = "UNIVERSITY OF ZIMBABWE";
    float captionSize = crestWidth * .79f / measure(caption, bold, 1);
    text(
        caption,
        crestLeft + crestWidth * .105f,
        center + crestHeight * .4f,
        bold,
        captionSize,
        Color.BLACK);
    return crestLeft + crestWidth;
  }

  void fields(List<Field> fields, float end) throws IOException {
    float x = LEFT;
    for (var field : fields) {
      float labelWidth = measure(field.label(), regular, 9) + 6;
      if (x > LEFT) {
        if (x + 32 + labelWidth + measure(field.value(), bold, 9.3f) > end) {
          x = LEFT;
          y += 16;
        } else {
          rule(x + 16, y + 9, x + 16, y + 20, RULE, .7f);
          x += 32;
        }
      }
      text(field.label(), x, y + 18, regular, 9, MUTED);
      x += labelWidth;
      var lines = wrap(field.value(), bold, 9.3f, end - x);
      for (String line : lines) {
        text(line, x, y + 18, bold, 9.3f, INK);
        y += 13;
      }
      y -= 13;
      x += measure(lines.getLast(), bold, 9.3f);
    }
    y += 28;
  }

  float signatureSpace() {
    if (signatureRows != null) return signatureRows.space();
    return header.signatories().isEmpty() ? 0 : 101;
  }

  void finish() throws IOException {
    var people = header.signatories();
    if (!people.isEmpty()) {
      if (y > bottom - signatureSpace()) next();
      if (signatureRows != null) signatureRows.draw();
      else drawSignatureColumns(people);
    }
    close();
    int count = document.getNumberOfPages();
    int number = 0;
    for (PDPage page : document.getPages()) {
      stream =
          new PDPageContentStream(
              document, page, PDPageContentStream.AppendMode.APPEND, true, true);
      float top = size.getHeight() - 51;
      rule(LEFT, top, right, top, RULE, .7f);
      stream.drawImage(wordmark, LEFT - 1.5f, 24, 53, 19.2f);
      rule(LEFT + 62, top + 11, LEFT + 62, top + 25, RULE, .7f);
      text(
          "Generated " + TIMESTAMP.format(header.generatedAt()),
          LEFT + 73,
          top + 21,
          regular,
          8.4f,
          MUTED);
      aligned("Page " + (++number) + " of " + count, right, top + 21, bold, 8.8f, NAVY);
      close();
    }
  }

  private void drawSignatureColumns(List<Signatory> people) throws IOException {
    float slot = (width + 22) / Math.max(people.size(), 2) - 22;
    float top = bottom - 89;
    for (int i = 0; i < people.size(); i++) {
      var signer = people.get(i);
      float x = LEFT + i * (slot + 22);
      rule(x, top, x + slot, top, RULE, .7f);
      text(signer.role().toUpperCase(Locale.ROOT), x, top + 16, bold, 8, NAVY);
      float baseline = top + 31;
      for (String name : wrap(signer.name(), bold, 10, slot)) {
        text(name, x, baseline, bold, 10, INK);
        baseline += 11;
      }
      for (String office : wrap(signer.office(), regular, 8.5f, slot)) {
        text(office, x, baseline, regular, 8.5f, MUTED);
        baseline += 10;
      }
      if (baseline > top + 72)
        throw new IllegalArgumentException("Signatory exceeds signature space");
      float date = x + slot * .65f;
      rule(x, top + 76, date - 12, top + 76, MUTED, .6f);
      rule(date, top + 76, x + slot, top + 76, MUTED, .6f);
      text("Signature", x, top + 87, regular, 8, MUTED);
      text("Date", date, top + 87, regular, 8, MUTED);
    }
  }

  void fill(float x, float top, float w, float height, Color color) throws IOException {
    stream.setNonStrokingColor(color);
    stream.addRect(x, size.getHeight() - top - height, w, height);
    stream.fill();
  }

  void rule(float x, float top, float end, float endY, Color color, float lineWidth)
      throws IOException {
    stream.setStrokingColor(color);
    stream.setLineWidth(lineWidth);
    stream.moveTo(x, size.getHeight() - top);
    stream.lineTo(end, size.getHeight() - endY);
    stream.stroke();
  }

  void aligned(String value, float end, float baseline, PDFont font, float fontSize, Color color)
      throws IOException {
    text(value, end - measure(value, font, fontSize), baseline, font, fontSize, color);
  }

  void text(String value, float x, float baseline, PDFont font, float fontSize, Color color)
      throws IOException {
    stream.setNonStrokingColor(color);
    stream.beginText();
    stream.setFont(font, fontSize);
    stream.newLineAtOffset(x, size.getHeight() - baseline);
    stream.showText(value);
    stream.endText();
  }

  static float measure(String value, PDFont font, float fontSize) throws IOException {
    return font.getStringWidth(value) * fontSize / 1000;
  }

  static List<String> wrap(String value, PDFont font, float fontSize, float available)
      throws IOException {
    String clean = value.replaceAll("\\s+", " ").strip();
    try {
      font.encode(clean);
    } catch (IllegalArgumentException unsupported) {
      StringBuilder safe = new StringBuilder();
      for (int point : clean.codePoints().toArray()) {
        try {
          font.encode(Character.toString(point));
          safe.appendCodePoint(point);
        } catch (IllegalArgumentException missing) {
          safe.append('?');
        }
      }
      clean = safe.toString();
    }
    if (measure(clean, font, fontSize) <= available) return List.of(clean);
    var lines = new ArrayList<String>();
    String current = "";
    for (String word : clean.split(" ")) {
      String candidate = current.isEmpty() ? word : current + " " + word;
      if (measure(candidate, font, fontSize) <= available) {
        current = candidate;
        continue;
      }
      if (!current.isEmpty()) lines.add(current);
      current = "";
      for (int i = 0; i < word.length(); i++) {
        char letter = word.charAt(i);
        if (!current.isEmpty() && measure(current + letter, font, fontSize) > available) {
          lines.add(current);
          current = "";
        }
        current += letter;
      }
    }
    lines.add(current);
    return lines;
  }

  public void close() throws IOException {
    if (stream != null) {
      stream.close();
      stream = null;
    }
  }
}
