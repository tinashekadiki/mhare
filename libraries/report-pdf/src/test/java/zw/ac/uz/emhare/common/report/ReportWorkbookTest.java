package zw.ac.uz.emhare.common.report;

import static org.assertj.core.api.Assertions.*;

import java.io.*;
import java.time.Instant;
import java.util.List;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

/**
 * @author Tinashe K
 */
class ReportWorkbookTest {
  @Test
  void manualSigningPanelFollowsTheLastRecordOutsideTheFilterAndRepeatedHeadings()
      throws IOException {
    var header =
        ReportHeader.snapshot(
                "Faculty selection",
                ReportHeader.Orientation.LANDSCAPE,
                Instant.EPOCH,
                Instant.EPOCH,
                List.of())
            .withSignatories(
                List.of(
                    new ReportHeader.Signatory("Reviewed by", "", ""),
                    new ReportHeader.Signatory("Selected by", "", "")));
    var out = new ByteArrayOutputStream();
    ReportWorkbook.write(
        header,
        "Report",
        List.of(
            "Application",
            "Applicant",
            "Intake",
            "Programmes",
            "O Level",
            "A Level",
            "Other qualifications",
            "Points",
            "Decision (Y/N)"),
        java.util.Collections.nCopies(120, List.of("A123")),
        out);
    try (var book = new XSSFWorkbook(new ByteArrayInputStream(out.toByteArray()))) {
      var sheet = book.getSheetAt(0);
      assertThat(sheet.getCTWorksheet().getAutoFilter().getRef()).isEqualTo("A4:I124");
      assertThat(sheet.getRepeatingRows().getLastRow()).isEqualTo(3);
      assertThat(sheet.getRow(123).getCell(0).toString()).isEqualTo("A123");
      assertThat(sheet.getLastRowNum()).isEqualTo(127);
      org.junit.jupiter.api.Assertions.assertNull(sheet.getRow(124));
      assertThat(sheet.getRow(125).getCell(1).toString()).isEqualTo("Name");
      assertThat(sheet.getRow(125).getCell(3).toString()).isEqualTo("Signature");
      assertThat(sheet.getRow(125).getCell(4).toString()).isEqualTo("Date");
      assertThat(sheet.getRow(126).getCell(0).toString()).isEqualTo("Reviewed by");
      assertThat(sheet.getRow(127).getCell(0).toString()).isEqualTo("Selected by");
      for (int row : List.of(126, 127)) {
        assertThat(sheet.getRow(row).getHeightInPoints()).isGreaterThanOrEqualTo(36f);
        for (int col : List.of(1, 3, 4)) {
          var cell = sheet.getRow(row).getCell(col);
          assertThat(cell.toString()).isEmpty();
          assertThat(cell.getCellStyle().getBorderBottom())
              .isEqualTo(org.apache.poi.ss.usermodel.BorderStyle.THIN);
        }
      }
    }
  }

  @Test
  void usesTheSameNamedOfficersAsThePdfOnNarrowReports() throws IOException {
    var header =
        ReportHeader.snapshot(
                "Checks",
                ReportHeader.Orientation.PORTRAIT,
                Instant.EPOCH,
                Instant.EPOCH,
                List.of())
            .withSignatories(
                List.of(new ReportHeader.Signatory("Checked by", "A. Example", "Registrar")));
    for (boolean empty : List.of(true, false)) {
      var output = new ByteArrayOutputStream();
      ReportWorkbook.write(
          header,
          "Report",
          List.of("Number"),
          empty ? List.of() : List.of(List.of("A123")),
          output);
      try (var book = new XSSFWorkbook(new ByteArrayInputStream(output.toByteArray()))) {
        var sheet = book.getSheetAt(0);
        int last = empty ? 6 : 7;
        assertThat(sheet.getLastRowNum()).isEqualTo(last);
        assertThat(sheet.getRow(last - 1).getCell(2).toString()).isEqualTo("Designation");
        var row = sheet.getRow(last);
        assertThat(row.getCell(0).toString()).isEqualTo("Checked by");
        assertThat(row.getCell(1).toString()).isEqualTo("A. Example");
        assertThat(row.getCell(2).toString()).isEqualTo("Registrar");
        assertThat(row.getCell(3).toString()).isEmpty();
        assertThat(row.getCell(4).toString()).isEmpty();
      }
    }
  }

  @Test
  void preservesBlankValuesAndEscapesFormulaPrefixesInWideRegisters() throws IOException {
    for (var prefix : List.of("+", "-", "@", "=", "\r", "\t"))
      assertThat(ReportWorkbook.spreadsheetSafe(prefix + "1")).isEqualTo("'" + prefix + "1");
    assertThat(ReportWorkbook.spreadsheetSafe("")).isEmpty();
    var header =
        ReportHeader.snapshot(
            "Register", ReportHeader.Orientation.PORTRAIT, Instant.EPOCH, Instant.EPOCH, List.of());
    for (var columns :
        List.of(List.of("Applicant name", "Email", "Programme choices"), List.<String>of())) {
      var out = new ByteArrayOutputStream();
      ReportWorkbook.write(header, "Register", columns, List.of(), out);
      try (var book = new XSSFWorkbook(new ByteArrayInputStream(out.toByteArray()))) {
        assertThat(book.getSheetAt(0).getPrintSetup().getLandscape()).isFalse();
      }
    }
  }

  @Test
  void keepsLongTitlesVisibleWhenTheRegisterExtendsBeyondTheScreen() throws IOException {
    var header =
        ReportHeader.snapshot(
            "Faculty selection list: AEROV · BACHELOR OF SCIENCE HONOURS DEGREE IN AERONAUTICAL ENGINEERING (AVIONICS)",
            ReportHeader.Orientation.LANDSCAPE,
            Instant.EPOCH,
            Instant.EPOCH,
            List.of());
    var out = new ByteArrayOutputStream();
    ReportWorkbook.write(
        header,
        "Report",
        List.of("Application", "Applicant", "Intake", "Programmes", "O Level", "A Level", "Points"),
        List.of(),
        out);
    try (var book = new XSSFWorkbook(new ByteArrayInputStream(out.toByteArray()))) {
      var sheet = book.getSheetAt(0);
      assertThat(sheet.getMergedRegion(0).formatAsString()).isEqualTo("B1:D1");
      assertThat(sheet.getRow(0).getHeightInPoints()).isGreaterThan(55f);
      assertThat(sheet.getRow(0).getCell(1).toString()).isEqualTo(header.title());
    }
  }

  @Test
  void rendersTreeAndProgrammeAboveFrozenColumns() throws IOException {
    var now = Instant.parse("2027-01-01T12:00:00Z");
    var header =
        ReportHeader.snapshot(
            "Balances",
            ReportHeader.Orientation.LANDSCAPE,
            now,
            now,
            List.of(
                new ReportHeader.Field("Unit tree", "Science > Computing"),
                new ReportHeader.Field("Programme", "HCS")));
    var out = new ByteArrayOutputStream();
    ReportWorkbook.write(
        header, "Report", List.of("Student", "Balance"), List.of(List.of("001", "=2")), out);
    try (var book = new XSSFWorkbook(new ByteArrayInputStream(out.toByteArray()))) {
      var sheet = book.getSheetAt(0);
      var title = sheet.getRow(0).getCell(1);
      assertThat(title.toString()).isEqualTo("Balances");
      assertThat(title.getCellStyle().getAlignment())
          .isEqualTo(org.apache.poi.ss.usermodel.HorizontalAlignment.RIGHT);
      assertThat(book.getFontAt(title.getCellStyle().getFontIndex()).getFontHeightInPoints())
          .isEqualTo((short) 18);
      assertThat(sheet.getRow(1).getCell(1).toString()).contains("AS AT", "1 Jan 2027");
      assertThat(sheet.isDisplayGridlines()).isFalse();
      assertThat(sheet.getFooter().getLeft()).contains("14:00", "CAT");
      assertThat(sheet.getRow(3).getCell(0).toString()).contains("Science > Computing");
      assertThat(sheet.getRow(4).getCell(0).toString()).contains("HCS");
      assertThat(sheet.getRow(5).getCell(0).toString()).isEqualTo("Student");
      assertThat(sheet.getLastRowNum()).isEqualTo(6);
      assertThat(sheet.getRow(6).getCell(0).toString()).isEqualTo("001");
      assertThat(sheet.getRow(6).getCell(1).toString()).isEqualTo("'=2");
      assertThat(sheet.getPaneInformation().isFreezePane()).isTrue();
      assertThat(book.getAllPictures()).hasSize(2);
      var shapes = sheet.getDrawingPatriarch().getShapes();
      assertThat(sheet.getActiveCell().getRow()).isEqualTo(6);
      assertThat(sheet.getRow(2).getHeightInPoints()).isGreaterThanOrEqualTo(10f);
      assertThat(shapes).hasSize(4);
      var accent = (org.apache.poi.xssf.usermodel.XSSFSimpleShape) shapes.getLast();
      assertThat(accent.getAnchor().getDx2()).isEqualTo(org.apache.poi.util.Units.toEMU(51));
      assertThat(shapes.get(1)).isInstanceOf(org.apache.poi.xssf.usermodel.XSSFSimpleShape.class);
      int previousRight = 0;
      for (var drawing : List.of(shapes.getFirst(), shapes.get(2))) {
        var picture = (org.apache.poi.xssf.usermodel.XSSFPicture) drawing;
        var position = picture.getClientAnchor();
        assertThat(position.getDx1()).isGreaterThan(previousRight);
        var width = position.getDx2() - position.getDx1();
        var image =
            javax.imageio.ImageIO.read(
                new ByteArrayInputStream(picture.getPictureData().getData()));
        double height = position.getDy2() - position.getDy1();
        for (int i = position.getRow1(); i < position.getRow2(); i++)
          height += sheet.getRow(i).getHeightInPoints() * org.apache.poi.util.Units.EMU_PER_POINT;
        assertThat(width / height)
            .isCloseTo(image.getWidth() / (double) image.getHeight(), within(0.002));
        assertThat(height / org.apache.poi.util.Units.EMU_PER_POINT)
            .isCloseTo(previousRight == 0 ? 33.48 : 54.56, within(0.01));
        previousRight = position.getDx2();
      }
      assertThat(previousRight)
          .isLessThan(
              (int) (sheet.getColumnWidthInPixels(0) * org.apache.poi.util.Units.EMU_PER_PIXEL));
    }
  }
}
