package zw.ac.uz.emhare.academicsetup.catalogueimport;

import static org.assertj.core.api.Assertions.*;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.*;
import java.util.zip.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

/**
 * @author Tinashe K
 */
class CatalogueFileBoundariesTest {
  static final List<String> COLS = List.of("code", "name");

  static List<CatalogueRow> csv(String file) {
    return CatalogueFileReader.read("template.csv", file.getBytes(StandardCharsets.UTF_8), COLS);
  }

  interface Worksheet {
    void fill(org.apache.poi.ss.usermodel.Sheet sheet);
  }

  static byte[] workbook(Worksheet draw) throws Exception {
    try (var w = new XSSFWorkbook();
        var out = new ByteArrayOutputStream()) {
      var s = w.createSheet();
      var h = s.createRow(0);
      h.createCell(0).setCellValue("code");
      h.createCell(1).setCellValue("name");
      draw.fill(s);
      w.write(out);
      return out.toByteArray();
    }
  }

  static List<CatalogueRow> xlsx(byte[] f) {
    return CatalogueFileReader.read("example.XLSX", f, COLS);
  }

  @Test
  void acceptsTwoThousandDataRowsPlusTheHeaderInBothFormats() throws Exception {
    assertThat(csv("code,name\n" + "X,Y\n".repeat(2000))).hasSize(2000);
    assertThat(
            xlsx(
                workbook(
                    sheet -> {
                      for (int i = 1; i <= 2000; i++)
                        sheet.createRow(i).createCell(0).setCellValue("X" + i);
                    })))
        .hasSize(2000);
    assertThatThrownBy(
            () -> xlsx(workbook(sheet -> sheet.createRow(2001).createCell(0).setCellValue("X"))))
        .hasMessageContaining("2000");
  }

  @Test
  void rejectsInvalidInputWithAnActionableMessage() throws Exception {
    assertThatThrownBy(() -> csv("code,name\n")).hasMessageContaining("at least one");
    assertThatThrownBy(() -> csv("name,code\n1,2")).hasMessageContaining("header");
    assertThatThrownBy(() -> csv("code,name\nX,Y,Z")).hasMessageContaining("Row 2");
    assertThatThrownBy(() -> csv("code,name\n" + "X,Y\n".repeat(2001)))
        .hasMessageContaining("2000");
    assertThatThrownBy(() -> csv("code,name\n\"no closing quote"))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> CatalogueFileReader.read("test.xls", new byte[3], COLS))
        .hasMessageContaining("CSV or XLSX");
    assertThatThrownBy(() -> CatalogueFileReader.read("test.csv", new byte[] {(byte) 0xff}, COLS))
        .hasMessageContaining("Cannot read");
    assertThatThrownBy(() -> CatalogueFileReader.read("test.csv", new byte[512 * 1024 + 1], COLS))
        .hasMessageContaining("512");
    assertThat(csv("\uFEFFcode,name\n , \n ABC , Name "))
        .containsExactly(new CatalogueRow(3, Map.of("code", "ABC", "name", "Name")));
    assertThatThrownBy(() -> xlsx("not a workbook".getBytes()))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> xlsx(workbook(s -> s.getWorkbook().createSheet())))
        .hasMessageContaining("one worksheet");
    assertThatThrownBy(
            () -> xlsx(workbook(s -> s.createRow(1).createCell(2).setCellValue("extra"))))
        .hasMessageContaining("extra column");
    assertThatThrownBy(
            () -> xlsx(workbook(s -> s.createRow(1).createCell(0).setCellFormula("1+1"))))
        .hasMessageContaining("Paste values");
    assertThatThrownBy(() -> xlsx(workbook(s -> s.shiftRows(0, 0, 2))))
        .hasMessageContaining("header");
  }

  @Test
  void excelReadsNumbersBooleansBlankCellsAndDates() throws Exception {
    var rows =
        xlsx(
            workbook(
                s -> {
                  var first = s.createRow(1);
                  first.createCell(0).setCellValue(12.5);
                  first.createCell(1).setCellValue(true);
                  var second = s.createRow(2);
                  var d = second.createCell(1);
                  d.setCellValue(LocalDate.of(2027, 1, 2));
                  var style = s.getWorkbook().createCellStyle();
                  style.setDataFormat(s.getWorkbook().createDataFormat().getFormat("yyyy-mm-dd"));
                  d.setCellStyle(style);
                  s.createRow(3).createCell(0).setBlank();
                }));
    assertThat(rows)
        .containsExactly(
            new CatalogueRow(2, Map.of("code", "12.5", "name", "true")),
            new CatalogueRow(3, Map.of("code", "", "name", "2027-01-02")));
  }

  @Test
  void rejectsExcessiveArchiveExpansionAndEntryCounts() throws Exception {
    for (boolean many : List.of(true, false)) {
      var out = new ByteArrayOutputStream();
      try (var z = new ZipOutputStream(out)) {
        for (int i = 0; i < (many ? 129 : 1); i++) {
          z.putNextEntry(new ZipEntry("x" + i));
          if (!many) z.write(new byte[8 * 1024 * 1024 + 1]);
          z.closeEntry();
        }
      }
      assertThatThrownBy(() -> xlsx(out.toByteArray()))
          .hasMessageContaining(many ? "too many entries" : "8 MiB");
    }
  }

  @Test
  void explainsIncorrectCellTypes() {
    var row = new CatalogueRow(2, Map.of("x", "wrong"));
    assertThatThrownBy(() -> row.integer("x")).hasMessageContaining("whole number");
    assertThatThrownBy(() -> row.decimal("x")).hasMessageContaining("decimal");
    assertThatThrownBy(() -> row.flag("x")).hasMessageContaining("true or false");
    assertThatThrownBy(() -> row.date("x")).hasMessageContaining("YYYY-MM-DD");
  }
}
