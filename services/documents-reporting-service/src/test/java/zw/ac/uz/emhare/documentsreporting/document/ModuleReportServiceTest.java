package zw.ac.uz.emhare.documentsreporting.document;

import static org.assertj.core.api.Assertions.*;

import java.io.*;
import java.time.*;
import java.util.*;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.Authentication;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * @author Tinashe K
 */
class ModuleReportServiceTest {
  private final Authentication actor =
      new TestingAuthenticationToken("staff", null, "ROLE_system-admin");
  private final ModuleReportService reports =
      new ModuleReportService(null, Clock.systemUTC()) {
        @Override
        JsonNode fetch(
            Authentication auth, String service, String path, Map<String, String> query) {
          var json = new JsonMapper();
          if (query.containsKey("size")) {
            if ("missing items".equals(query.get("search")))
              return json.readTree("{\"totalElements\":5001}");
            return json.readTree(
                """
 {"items":[{"studentNumber":"R001","title":"Example","baseBalance":42.12,"ratingStatus":"UNRATED","baseAmount":null}],"totalElements":1,"totalItems":1}
 """);
          }
          return json.readTree(
              """
 {"active":1,"groups":{"OPEN":5},"months":[{"month":1,"value":2}]}
 """);
        }
      };

  @Test
  void boundsPaginatedDataAndLoadsOnlyTheSelectedPeriod() throws Exception {
    var mapper = new JsonMapper();
    var scope = UUID.randomUUID().toString();
    var reports =
        new ModuleReportService(null, Clock.systemUTC()) {
          @Override
          JsonNode fetch(
              Authentication user, String service, String path, Map<String, String> params) {
            if (path.contains("academicPeriods")) {
              assertThat(params).containsEntry("ids", scope);
              return mapper.readTree("{\"items\":[{\"code\":\"AUG2027\"}]}");
            }
            if (path.endsWith("overview")) {
              assertThat(params).containsEntry("academicPeriodId", scope);
              return mapper.readTree("{\"registered\":7,\"other\":[{}],\"name\":\"period\"}");
            }
            int page = Integer.parseInt(params.get("page"));
            return mapper.readTree(
                switch (params.getOrDefault("search", "")) {
                  case "empty" -> "{\"items\":[],\"totalElements\":2}";
                  case "missing" -> "{}";
                  case "invalid" -> "{\"items\":{},\"totalElements\":2}";
                  case "extra" -> "{\"items\":[{}],\"totalElements\":0}";
                  case "changed" -> "{\"items\":[{}],\"totalElements\":" + (page + 2) + "}";
                  default ->
                      "{\"items\":[{\"studentNumber\":\"R" + page + "\"}],\"totalElements\":2}";
                });
          }
        };
    var file = reports.render(actor, "student-records", Map.of("academicPeriodId", scope), i -> {});
    try (var pdf = Loader.loadPDF(file.pdf())) {
      assertThat(new PDFTextStripper().getText(pdf)).contains("AUG2027", "Registered");
    }
    assertThat(new String(reports.render(actor, "balances", Map.of(), i -> {}).csv()))
        .contains("R0", "R1");
    for (var search : List.of("empty", "missing", "changed", "extra", "invalid"))
      assertThatThrownBy(() -> reports.render(actor, "balances", Map.of("search", search), i -> {}))
          .isInstanceOf(IllegalStateException.class);
  }

  @Test
  void checksPermissionsAndFormatsAcrossModules() throws Exception {
    var codes = reports.catalogue(actor);
    assertThat(codes).hasSize(13 + TableReports.entries.size());
    assertThat(
            reports.catalogue(
                new TestingAuthenticationToken("staff", null, "PERM_FINANCE_COLLECTIONS_READ")))
        .containsKeys("payments", "table-payments")
        .doesNotContainKey("table-invoices");
    assertThat(
            reports.catalogue(
                new TestingAuthenticationToken("staff", null, "PERM_ACADEMIC_SETUP_UNIT_MANAGE")))
        .containsKeys("academic-setup", "table-academicUnits")
        .doesNotContainKey("table-programmes");
    for (var code : codes.keySet()) {
      if (code.startsWith("table-")) continue;
      var steps = new ArrayList<Integer>();
      var output = reports.render(actor, code, Map.of("search", "R0"), steps::add);
      assertThat(steps).containsExactly(2, 3);
      try (var pdf = Loader.loadPDF(output.pdf());
          var workbook = new XSSFWorkbook(new ByteArrayInputStream(output.xlsx()))) {
        assertThat(new PDFTextStripper().getText(pdf)).contains(codes.get(code));
        assertThat(workbook.getAllPictures()).hasSize(2);
        assertThat(workbook.getSheetAt(0).getRow(1).getCell(1).toString()).contains("AS AT");
        assertThat(workbook.getSheetAt(0).getRow(0).getCell(1).toString())
            .isEqualTo(codes.get(code));
        if (code.equals("payments"))
          assertThat(new String(output.csv())).contains("UNRATED", "R001").doesNotContain("null");
        if (code.equals("balances")) assertThat(new String(output.csv())).contains("42.12");
      }
    }
    assertThatThrownBy(
            () -> reports.render(actor, "balances", Map.of("search", "missing items"), i -> {}))
        .hasMessage("Invalid register response");
  }
}
