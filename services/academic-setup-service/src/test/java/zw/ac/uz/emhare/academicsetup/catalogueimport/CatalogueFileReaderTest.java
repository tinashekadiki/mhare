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
}
