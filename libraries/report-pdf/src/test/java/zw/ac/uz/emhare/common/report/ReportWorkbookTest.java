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
      assertThat(sheet.getRow(0).getCell(1).toString()).contains("University of Zimbabwe");
      assertThat(sheet.getRow(2).getCell(1).toString()).contains("14:00", "CAT");
      assertThat(sheet.getRow(3).getCell(0).toString()).contains("Science > Computing");
      assertThat(sheet.getRow(4).getCell(0).toString()).contains("HCS");
      assertThat(sheet.getRow(5).getCell(0).toString()).isEqualTo("Student");
      assertThat(sheet.getRow(6).getCell(0).toString()).isEqualTo("001");
      assertThat(sheet.getRow(6).getCell(1).toString()).isEqualTo("'=2");
      assertThat(sheet.getPaneInformation().isFreezePane()).isTrue();
      assertThat(book.getAllPictures()).isNotEmpty();
    }
  }
}
