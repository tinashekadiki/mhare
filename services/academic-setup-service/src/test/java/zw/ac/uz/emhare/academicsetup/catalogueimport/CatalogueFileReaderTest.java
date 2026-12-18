package zw.ac.uz.emhare.academicsetup.catalogueimport;

import static org.assertj.core.api.Assertions.*;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

/**
 * @author Tinashe K
 */
class CatalogueFileReaderTest {
  @Test
  void readsQuotedCsvAndKeepsTheSpreadsheetRowNumber() {
    var rows =
        CatalogueFileReader.read(
            "units.csv",
            "code,name\r\nSCI,\"Science, Technology\"\r\n".getBytes(StandardCharsets.UTF_8),
            java.util.List.of("code", "name"));
    assertThat(rows).hasSize(1);
    assertThat(rows.getFirst().number()).isEqualTo(2);
    assertThat(rows.getFirst().text("name")).isEqualTo("Science, Technology");
  }

  @Test
  void reportsMalformedSpreadsheetRowsWithoutDiscardingValidOnes() throws Exception {
    var columns = java.util.List.of("code", "name");
    var errors = new java.util.ArrayList<CatalogueImportService.RowIssue>();
    try (var book = new org.apache.poi.xssf.usermodel.XSSFWorkbook();
        var output = new java.io.ByteArrayOutputStream()) {
      var sheet = book.createSheet();
      var header = sheet.createRow(0);
      header.createCell(0).setCellValue("code");
      header.createCell(1).setCellValue("name");
      sheet.createRow(1).createCell(0).setCellFormula("1+1");
      sheet.createRow(2).createCell(2).setCellValue("extra");
      sheet.createRow(3).createCell(0).setCellValue("VALID");
      book.write(output);
      var rows = CatalogueFileReader.read("units.xlsx", output.toByteArray(), columns, errors);
      assertThat(errors).extracting("row").containsExactly(2, 3);
      assertThat(rows).extracting("number").containsExactly(4);
    }
    errors.clear();
    var onlyErrors =
        CatalogueFileReader.read(
            "units.csv", "code,name\na\nb".getBytes(StandardCharsets.UTF_8), columns, errors);
    assertThat(onlyErrors).isEmpty();
    assertThat(errors).extracting("row").containsExactly(2, 3);
    assertThatThrownBy(
            () ->
                CatalogueFileReader.read(
                    "units.csv", "bad".getBytes(StandardCharsets.UTF_8), columns, errors))
        .hasMessageContaining("header");
    assertThatThrownBy(
            () ->
                CatalogueFileReader.read(
                    "units.csv", "code,name\nbad".getBytes(StandardCharsets.UTF_8), columns))
        .hasMessageContaining("columns");
    assertThatThrownBy(
            () ->
                CatalogueFileReader.read(
                    "units.csv",
                    "code,name".getBytes(StandardCharsets.UTF_8),
                    columns,
                    new java.util.ArrayList<>()))
        .hasMessageContaining("data row");
    assertThatThrownBy(
            () ->
                CatalogueFileReader.read(
                    "units.csv", "code,name".getBytes(StandardCharsets.UTF_8), columns))
        .hasMessageContaining("data row");
    assertThatThrownBy(
            () ->
                CatalogueFileReader.read(
                    "units.csv",
                    ("code,name\n" + "a,b\n".repeat(2001)).getBytes(StandardCharsets.UTF_8),
                    columns,
                    errors))
        .hasMessageContaining("2000");
  }
}
