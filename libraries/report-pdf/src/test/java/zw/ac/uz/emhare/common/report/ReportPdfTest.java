package zw.ac.uz.emhare.common.report;

import static org.assertj.core.api.Assertions.*;

import java.io.ByteArrayOutputStream;
import java.time.*;
import java.util.*;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.contentstream.operator.Operator;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.cos.COSNumber;
import org.apache.pdfbox.pdfparser.PDFStreamParser;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import zw.ac.uz.emhare.common.report.ReportHeader.*;
import zw.ac.uz.emhare.common.report.ReportPdf.Column;

/**
 * @author Tinashe K
 */
class ReportPdfTest {
  static final Instant NOW = Instant.parse("2026-09-30T22:15:00Z");
  static final List<Signatory> PEOPLE =
      List.of(
          new Signatory("Prepared by", "A. Officer", "Registration Officer"),
          new Signatory("Checked by", "B. Officer", "Assistant Registrar"),
          new Signatory("Approved by", "C. Officer", "Deputy Registrar (Academic)"));

  @ParameterizedTest
  @ValueSource(ints = {7, 8})
  void keepsSevenLineSelectionRowsTogetherWhenThereIsWritingRoom(int finalLines) throws Exception {
    String programme =
        "AEROV · BACHELOR OF SCIENCE HONOURS DEGREE IN AERONAUTICAL ENGINEERING (AVIONICS)";
    var header =
        ReportHeader.snapshot(
                "Faculty selection list: " + programme,
                Orientation.LANDSCAPE,
                NOW,
                NOW,
                List.of(
                    new Field(
                        "Unit tree",
                        "FACULTY OF ENGINEERING AND THE BUILT ENVIRONMENT > AUTOMOTIVE AND AERONAUTICAL ENGINEERING"),
                    new Field("Programme", programme),
                    new Field("Intake", "AUGUST 2027"),
                    new Field("Choices", "1")))
            .withSignatories(
                List.of(
                    new Signatory("Reviewed by", "", ""), new Signatory("Selected by", "", "")));
    var output = new ByteArrayOutputStream();
    var records = new ArrayList<List<String>>();
    for (int i = 1; i <= 3; i++)
      records.add(
          List.of(
              "" + i,
              "Application " + i,
              String.join("\n", Collections.nCopies(i == 3 ? finalLines : 7, "Mathematics A")),
              "Physics B",
              "12",
              ""));
    ReportPdf.write(
        header,
        output,
        body -> {
          body.signatureRows();
          body.table(
              List.of(
                  new Column("No.", 30),
                  new Column("Applicant", 190),
                  new Column("O Level", 200),
                  new Column("A Level", 190),
                  new Column("Points", 48),
                  new Column("Decision (Y/N)", 78)),
              records,
              List.of());
        });
    try (var pdf = Loader.loadPDF(output.toByteArray())) {
      assertThat(pdf.getNumberOfPages()).isEqualTo(finalLines == 7 ? 1 : 2);
      var reader = new PDFTextStripper();
      reader.setStartPage(pdf.getNumberOfPages());
      assertThat(reader.getText(pdf))
          .contains("Application 3", "Reviewed by", "Selected by", "Signature", "Date");
    }
  }

  @ParameterizedTest
  @ValueSource(ints = {0, 1, 2, 3})
  void repeatsBrandingAndColumnsAndSignsOnlyAtTheEnd(int n) throws Exception {
    for (var layout : Orientation.values()) {
      var report =
          new ReportHeader(
              "Registration by programme",
              layout,
              NOW,
              PeriodLabel.range(LocalDate.of(2026, 5, 1), LocalDate.of(2026, 8, 31)),
              List.of(new Field("Intake", "August 2026"), new Field("Campus", "Main campus")),
              PEOPLE.subList(0, n));
      var output = new ByteArrayOutputStream();
      var rows = new ArrayList<List<String>>();
      for (int i = 0; i < 92; i++) rows.add(List.of("Programme " + i, "100"));
      int pages =
          ReportPdf.write(
              report,
              output,
              pdf ->
                  pdf.table(
                      List.of(new Column("Programme name", 3), new Column("Registered", 1)),
                      rows,
                      List.of("Total", "9200")));
      try (var doc = Loader.loadPDF(output.toByteArray())) {
        assertThat(pages).isEqualTo(doc.getNumberOfPages()).isGreaterThan(1);
        for (int i = 1; i <= pages; i++) {
          var page = doc.getPage(i - 1);
          assertThat(page.getMediaBox().getWidth() > page.getMediaBox().getHeight())
              .isEqualTo(layout == Orientation.LANDSCAPE);
          assertThat(page.getResources().getXObjectNames()).hasSize(2);
          assertReportLogos(page);
          var reader = new PDFTextStripper();
          reader.setStartPage(i);
          reader.setEndPage(i);
          var text = reader.getText(doc);
          assertThat(text)
              .contains(
                  "UNIVERSITY OF ZIMBABWE",
                  "Registration by programme",
                  "REPORTING PERIOD",
                  "1 May 2026 – 31 Aug 2026",
                  "August 2026",
                  "Page " + i + " of " + pages,
                  "Generated 1 Oct 2026, 00:15 CAT",
                  "Programme name");
          assertThat(text.contains("Continued")).isEqualTo(i > 1);
          assertThat(text.split("Signature", -1).length - 1).isEqualTo(i == pages ? n : 0);
          if (i == pages) assertThat(text).contains("Total", "9200");
        }
      }
    }
  }

  private static void assertReportLogos(PDPage page) throws Exception {
    var tokens = new PDFStreamParser(page).parse();
    var images = new ArrayList<PDImageXObject>();
    var positions = new ArrayList<List<Float>>();
    for (int index = 0; index < tokens.size(); index++) {
      if (!(tokens.get(index) instanceof Operator op)) continue;
      if (op.getName().equals("cm")) {
        positions.add(
            tokens.subList(index - 6, index).stream()
                .map(value -> ((COSNumber) value).floatValue())
                .toList());
      }
      if (op.getName().equals("Do")) {
        images.add(
            (PDImageXObject) page.getResources().getXObject((COSName) tokens.get(index - 1)));
      }
    }
    assertThat(images).as("header wordmark, crest and original footer wordmark").hasSize(3);
    assertThat(images.getFirst().getCOSObject()).isSameAs(images.getLast().getCOSObject());
    assertThat(images.getFirst().getWidth()).isGreaterThan(2 * images.getFirst().getHeight());
    assertThat(images.get(1).getWidth()).isLessThan(2 * images.get(1).getHeight());
    var wordmark = positions.getFirst();
    var crest = positions.get(1);
    assertThat(wordmark.get(4) + wordmark.get(0)).isLessThan(crest.get(4));
    assertThat(wordmark.get(5) + wordmark.get(3) / 2)
        .isCloseTo(crest.get(5) + crest.get(3) / 2, within(.01f));
    assertThat(wordmark.get(3) / crest.get(3)).isCloseTo(54f / 88, within(.001f));
    assertThat(positions.getLast()).containsExactly(53f, 0f, 0f, 19.2f, 34.5f, 24f);
  }

  @Test
  void wrapsOversizeRowsAndLongTitlesWithoutLosingValues() throws Exception {
    var report =
        ReportHeader.snapshot(
            "Status changes for all registered applicants in a very long programme name",
            Orientation.PORTRAIT,
            NOW,
            NOW,
            List.of(
                new Field("Programme", "Applied Sciences ".repeat(6)),
                new Field("Academic year", "2026/27")));
    var output = new ByteArrayOutputStream();
    ReportPdf.write(
        report,
        output,
        pdf ->
            pdf.table(
                List.of(new Column("Number", 1), new Column("Student", 2)),
                List.of(List.of("APP-101", "ABC".repeat(1500) + " END")),
                List.of()));
    try (var doc = Loader.loadPDF(output.toByteArray())) {
      assertThat(doc.getNumberOfPages()).isGreaterThan(1);
      assertThat(new PDFTextStripper().getText(doc))
          .contains("AS AT", "1 Oct 2026", "END", "2026/27");
      var reader = new PDFTextStripper();
      for (int number = 1; number <= doc.getNumberOfPages(); number++) {
        reader.setStartPage(number);
        reader.setEndPage(number);
        assertThat(reader.getText(doc)).contains("APP-101");
      }
    }
  }

  @Test
  void coversChartsEmptyTablesAndUnsupportedGlyphs() throws Exception {
    var report =
        ReportHeader.snapshot("Applicants", Orientation.PORTRAIT, NOW, NOW, List.of())
            .withSignatories(PEOPLE);
    var output = new ByteArrayOutputStream();
    ReportPdf.write(
        report,
        output,
        pdf -> {
          pdf.summary(List.of());
          pdf.summary(List.of(new Field("Applications", "3")));
          pdf.chart("No values", List.of());
          pdf.chart(
              "Accepted",
              List.of(new ReportPdf.Bar("Science", 3), new ReportPdf.Bar("Engineering", 0)));
          pdf.paragraph("Long – name 📈");
          pdf.table(List.of(), List.of(), List.of());
          pdf.table(
              List.of(new Column("Programme", 1)), List.of(List.of("Final record")), List.of());
        });
    try (var doc = Loader.loadPDF(output.toByteArray())) {
      assertThat(new PDFTextStripper().getText(doc))
          .contains(
              "Accepted",
              "Science",
              "Long – name ?",
              "No records match",
              "Final record",
              "APPROVED BY")
          .doesNotContain("No values");
    }
  }

  @Test
  void promotesWideTablesToLandscapeEvenWithSummaryContent() throws Exception {
    var report = ReportHeader.snapshot("Register", Orientation.PORTRAIT, NOW, NOW, List.of());
    var out = new ByteArrayOutputStream();
    ReportPdf.write(
        report,
        out,
        pdf -> {
          pdf.summary(List.of(new Field("Applications", "1")));
          pdf.table(
              Collections.nCopies(12, new Column("Application", 1)),
              List.of(Collections.nCopies(12, "APP-2026-0001")),
              List.of());
        });
    try (var doc = Loader.loadPDF(out.toByteArray())) {
      var box = doc.getPage(0).getMediaBox();
      assertThat(box.getWidth()).isGreaterThan(box.getHeight());
      assertThat(new PDFTextStripper().getText(doc)).contains("APP-2026-0001", "Applications");
    }
  }

  @Test
  void rejectsInvalidPeriodsAndTooManySigners() {
    var date = LocalDate.of(2026, 9, 30);
    assertThatThrownBy(() -> PeriodLabel.range(date, date.minusDays(1)))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(
            () ->
                ReportHeader.snapshot("Applicants", Orientation.PORTRAIT, NOW, NOW, List.of())
                    .withSignatories(Collections.nCopies(4, PEOPLE.getFirst())))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void wrapsColumnHeadingsAndKeepsLastRowWithSignatories() throws Exception {
    for (int count : List.of(17, 18, 19, 20)) {
      var report =
          ReportHeader.snapshot("Applicants", Orientation.LANDSCAPE, NOW, NOW, List.of())
              .withSignatories(PEOPLE);
      var output = new ByteArrayOutputStream();
      ReportPdf.write(
          report,
          output,
          pdf ->
              pdf.table(
                  List.of(new Column("Programme", 12), new Column("Applications", 1)),
                  Collections.nCopies(count, List.of("Science", "13")),
                  List.of()));
      try (var doc = Loader.loadPDF(output.toByteArray())) {
        var reader = new PDFTextStripper();
        reader.setStartPage(doc.getNumberOfPages());
        assertThat(reader.getText(doc)).contains("Applications", "Science", "Signature");
      }
    }
  }

  @Test
  void repeatsWrappedCaptionsWithTheRowAndKeepsPaperSignaturesOnTheFinalPage() throws Exception {
    for (var orientation : Orientation.values()) {
      var output = new ByteArrayOutputStream();
      var header =
          ReportHeader.snapshot("Selections", orientation, NOW, NOW, List.of())
              .withSignatories(
                  List.of(
                      new Signatory("Reviewed by", "", ""), new Signatory("Selected by", "", "")));
      ReportPdf.write(
          header,
          output,
          body -> {
            body.signatureRows();
            body.table(
                List.of("1. " + "Applied Mathematics ".repeat(12) + "Honours", "2. Physics"),
                List.of(new Column("Applicant", 1), new Column("Subjects", 2)),
                List.of(List.of("APP-123", "Mathematics A\n".repeat(100) + "English B")),
                List.of());
          });
      try (var pdf = Loader.loadPDF(output.toByteArray())) {
        var reader = new PDFTextStripper();
        assertThat(pdf.getNumberOfPages()).isGreaterThan(1);
        for (int i = 1; i <= pdf.getNumberOfPages(); i++) {
          reader.setStartPage(i);
          reader.setEndPage(i);
          var text = reader.getText(pdf);
          assertThat(text)
              .containsSubsequence("1. Applied", "Honours", "2. Physics", "Applicant", "APP-123")
              .doesNotContain("Role", "Designation");
          if (i == pdf.getNumberOfPages()) {
            assertThat(text)
                .contains("English B", "Name", "Signature", "Date", "Reviewed by", "Selected by");
          } else assertThat(text).doesNotContain("Signature", "Reviewed by");
        }
      }
    }
  }

  @Test
  void rejectsCaptionsThatWouldFillAnEntirePage() {
    var header = ReportHeader.snapshot("Selections", Orientation.LANDSCAPE, NOW, NOW, List.of());
    assertThatThrownBy(
            () ->
                ReportPdf.write(
                    header,
                    new ByteArrayOutputStream(),
                    body ->
                        body.table(
                            Collections.nCopies(40, "Heading"),
                            List.of(new Column("Applicant", 1)),
                            List.of(List.of("APP-123")),
                            List.of())))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("no room for data");
  }

  @Test
  void keepsSignatureRowsOnTheLastPageWithWrappedOfficesInBothOrientations() throws Exception {
    for (var orientation : Orientation.values()) {
      var output = new ByteArrayOutputStream();
      var header =
          ReportHeader.snapshot("Selections", orientation, NOW, NOW, List.of())
              .withSignatories(
                  List.of(
                      PEOPLE.getFirst(),
                      new Signatory(
                          "Faculty representative",
                          "Tariro Example",
                          "Department of Engineering and Applied Mathematics"),
                      new Signatory("Selection", "", "")));
      ReportPdf.write(
          header,
          output,
          body -> {
            body.signatureRows();
            body.table(
                List.of(new Column("Applicant", 1)),
                Collections.nCopies(45, List.of("Example applicant")),
                List.of());
          });
      try (var document = Loader.loadPDF(output.toByteArray())) {
        var reader = new PDFTextStripper();
        int last = document.getNumberOfPages();
        assertThat(last).isGreaterThan(1);
        reader.setEndPage(last - 1);
        assertThat(reader.getText(document)).doesNotContain("Signature", "Tariro Example");
        reader.setStartPage(last);
        reader.setEndPage(last);
        assertThat(reader.getText(document))
            .contains(
                "Example applicant",
                "A. Officer",
                "Tariro Example",
                "Mathematics",
                "Selection",
                "Name",
                "Designation",
                "Date")
            .containsOnlyOnce("Signature");
      }
    }
  }
}
