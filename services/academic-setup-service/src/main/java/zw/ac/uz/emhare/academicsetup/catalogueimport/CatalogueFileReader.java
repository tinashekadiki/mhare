package zw.ac.uz.emhare.academicsetup.catalogueimport;

import java.io.*;
import java.math.BigDecimal;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.ZipInputStream;
import org.apache.commons.csv.CSVFormat;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

/**
 * Reads bounded, value-only catalogue files. No formula evaluation or external lookups. @author
 * Tinashe K
 */
final class CatalogueFileReader {
  static final int MAX_BYTES = 512 * 1024, MAX_ROWS = 2000;

  private CatalogueFileReader() {}

  static List<CatalogueRow> read(String filename, byte[] file, List<String> columns) {
    return read(filename, file, columns, null);
  }

  static List<CatalogueRow> read(
      String filename,
      byte[] file,
      List<String> columns,
      List<CatalogueImportService.RowIssue> errors) {
    if (file.length > MAX_BYTES)
      throw new IllegalArgumentException("Maximum file size is 512 KiB.");
    var reader = new CatalogueFileReader();
    var rows = new ArrayList<CatalogueRow>();
    try {
      String suffix = Objects.toString(filename, "").toLowerCase(Locale.ROOT);
      if (suffix.endsWith(".csv")) {
        String csv = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(file)).toString();
        try (var parser =
            CSVFormat.RFC4180.parse(new StringReader(csv.replaceFirst("^\uFEFF", "")))) {
          for (var record : parser) {
            int number = Math.toIntExact(record.getRecordNumber());
            reader.readRow(rows, columns, number, record::toList, errors);
          }
        }
      } else if (suffix.endsWith(".xlsx")) {
        checkExpandedSize(file);
        try (var book = new XSSFWorkbook(new ByteArrayInputStream(file))) {
          if (book.getNumberOfSheets() != 1)
            throw new IllegalArgumentException("Use one worksheet per file.");
          var sheet = book.getSheetAt(0);
          for (Row row : sheet) {
            int number = row.getRowNum() + 1;
            reader.readRow(
                rows,
                columns,
                number,
                () -> {
                  if (row.getLastCellNum() > columns.size())
                    throw new IllegalArgumentException(
                        "Unexpected extra column at row " + number + ".");
                  var values = new ArrayList<String>();
                  for (int i = 0; i < columns.size(); i++)
                    values.add(cellValue(row.getCell(i), number));
                  return values;
                },
                errors);
          }
        }
      } else throw new IllegalArgumentException("Choose a UTF-8 CSV or XLSX file.");
    } catch (IOException
        | UncheckedIOException
        | org.apache.poi.UnsupportedFileFormatException
        | org.apache.poi.ooxml.POIXMLException e) {
      throw new IllegalArgumentException(
          "Cannot read this file. Use the CSV template or a valid XLSX workbook.", e);
    }
    if (rows.isEmpty() && (errors == null || errors.isEmpty()))
      throw new IllegalArgumentException(
          "The file must include a header and at least one data row.");
    return rows;
  }

  private boolean headerRead;

  private void readRow(
      List<CatalogueRow> rows,
      List<String> columns,
      int number,
      java.util.function.Supplier<List<String>> cells,
      List<CatalogueImportService.RowIssue> errors) {
    if (number > MAX_ROWS + 1)
      throw new IllegalArgumentException("Maximum " + MAX_ROWS + " data rows per file.");
    try {
      accept(rows, columns, number, cells.get());
    } catch (IllegalArgumentException invalid) {
      if (errors == null || !headerRead) throw invalid;
      errors.add(new CatalogueImportService.RowIssue(number, "", invalid.getMessage(), false));
    }
  }

  private void accept(List<CatalogueRow> rows, List<String> columns, int number, List<String> raw) {

    var values = raw.stream().map(String::trim).toList();
    if (!headerRead) {
      if (number != 1 || !columns.equals(values))
        throw new IllegalArgumentException("Use the template header: " + String.join(",", columns));
      headerRead = true;
      return;
    }
    if (values.stream().allMatch(String::isEmpty)) return;
    if (values.size() != columns.size())
      throw new IllegalArgumentException("Row " + number + " has the wrong number of columns.");
    var map = new LinkedHashMap<String, String>();
    for (int i = 0; i < columns.size(); i++) map.put(columns.get(i), values.get(i));
    rows.add(new CatalogueRow(number, map));
  }

  private static String cellValue(Cell cell, int row) {
    if (cell == null) return "";
    return switch (cell.getCellType()) {
      case BLANK -> "";
      case STRING -> cell.getStringCellValue();
      case BOOLEAN -> Boolean.toString(cell.getBooleanCellValue());
      case NUMERIC ->
          DateUtil.isCellDateFormatted(cell)
              ? cell.getLocalDateTimeCellValue().toLocalDate().toString()
              : BigDecimal.valueOf(cell.getNumericCellValue()).stripTrailingZeros().toPlainString();
      default ->
          throw new IllegalArgumentException(
              "Row " + row + " contains a formula or error. Paste values only.");
    };
  }

  private static void checkExpandedSize(byte[] bytes) throws IOException {
    try (var zip = new ZipInputStream(new ByteArrayInputStream(bytes))) {
      long total = 0;
      int entries = 0;
      byte[] buffer = new byte[8192];
      while (zip.getNextEntry() != null) {
        if (++entries > 128)
          throw new IllegalArgumentException("Workbook contains too many entries.");
        int n;
        while ((n = zip.read(buffer)) != -1) {
          total += n;
          if (total > 8L * 1024 * 1024)
            throw new IllegalArgumentException("Workbook expands beyond 8 MiB.");
        }
      }
    }
  }
}
