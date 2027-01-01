package zw.ac.uz.emhare.documentsreporting.document;

import static org.assertj.core.api.Assertions.*;

import java.io.ByteArrayInputStream;
import java.time.Clock;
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
class TableReportTest {
  private final Authentication actor =
      new TestingAuthenticationToken("staff", null, "PERM_FINANCE_COLLECTIONS_READ");
  private final List<Map<String, String>> requests = new ArrayList<>();
  private final ModuleReportService reports =
      new ModuleReportService(null, Clock.systemUTC()) {
        @Override
        JsonNode fetch(
            Authentication user, String service, String path, Map<String, String> params) {
          assertThat(user).isSameAs(actor);
          assertThat(service).isEqualTo("finance");
          assertThat(path).isEqualTo("finance/registers/payments");
          requests.add(Map.copyOf(params));
          return new JsonMapper()
              .readTree(
                  """
        {"items":[{"paymentNumber":"PAY-%s","ratingStatus":"UNRATED","transactionCurrencyCode":"ZWG","transactionAmount":17,"baseAmount":null,"studentNumber":"=danger","secret":"hidden"}],"totalElements":2}
        """
                      .formatted(params.get("page")));
        }
      };

  @Test
  void scopedRegisterUsesAllPagesAndFreezesOnlyAllowedColumns() throws Exception {
    assertThat(reports.catalogue(actor))
        .containsKey("table-payments")
        .doesNotContainKeys("table-invoices", "table-users");
    var files =
        reports.render(
            actor,
            "table-payments",
            Map.of("queue", "UNRATED", "search", "school", "filter.studentNumber", "abc"),
            i -> {});
    assertThat(requests)
        .hasSize(2)
        .allSatisfy(
            q ->
                assertThat(q)
                    .containsEntry("queue", "UNRATED")
                    .containsEntry("filter.studentNumber", "abc")
                    .containsEntry("search", "school"));
    assertThat(new String(files.csv()))
        .contains("PAY-0", "PAY-1", "UNRATED", "ZWG", "'=danger")
        .doesNotContain("hidden", "null");
    try (var pdf = Loader.loadPDF(files.pdf());
        var book = new XSSFWorkbook(new ByteArrayInputStream(files.xlsx()))) {
      assertThat(new PDFTextStripper().getText(pdf))
          .contains("PAY-0", "PAY-1", "school", "UNRATED")
          .doesNotContain("hidden");
      assertThat(book.getSheetAt(0).getLastRowNum()).isGreaterThan(3);
    }
  }

  private static final String ID = UUID.randomUUID().toString();
  private final JsonMapper json = new JsonMapper();

  private ModuleReportService fixture(String... responses) {
    var answers = new ArrayDeque<>(List.of(responses));
    return new ModuleReportService(null, Clock.systemUTC()) {
      @Override
      JsonNode fetch(Authentication user, String service, String path, Map<String, String> params) {
        requests.add(Map.copyOf(params));
        return json.readTree(answers.remove());
      }
    };
  }

  private List<List<String>> rows(String code, Map<String, String> params, String... responses) {
    var rows = new ArrayList<List<String>>();
    new TableReports(fixture(responses), actor)
        .collect(TableReports.entries.get("table-" + code), params, new ArrayList<>(), rows);
    return rows;
  }

  @Test
  void catalogueAndOwnerContracts() {
    var options = reports.tables(actor);
    assertThat(options).containsKey("table-exchangeRates").doesNotContainKey("table-users");
    assertThat(options.get("table-payments").columns()).containsEntry("baseAmount", "Amount (USD)");
    var admin = new TestingAuthenticationToken("staff", null, "ROLE_system-admin");
    assertThat(reports.tables(admin)).hasSize(TableReports.entries.size());
    for (var entry : TableReports.entries.values()) {
      assertThat(entry.columns())
          .doesNotHaveDuplicates()
          .doesNotContain("id", "applicantNumber", "password", "connection");
      assertThat(entry.path()).matches("[a-zA-Z0-9/{}-]+");
      assertThat(entry.home()).matches("[a-z/-]+");
    }
    assertThat(
            rows(
                "applications",
                Map.of(
                    "programmeId",
                    ID,
                    "stage",
                    "OFFER",
                    "sort",
                    "stage",
                    "direction",
                    "asc",
                    "match",
                    "stage",
                    "contains",
                    "off"),
                """
      {"items":[{"code":"BSC","name":"Computing"}]}
      """,
                """
      {"content":[{"stage":"OFFER"},{"stage":"OTHER"}],"totalElements":2}
      """))
        .hasSize(1);
    assertThat(rows("editorial", Map.of("search", "Graduation"), "{\"items\":[],\"totalItems\":0}"))
        .isEmpty();
    assertThat(requests.getLast()).containsEntry("query", "Graduation");
    assertThat(rows("accountEntries", Map.of("recordId", ID), "{\"lines\":[],\"totalElements\":0}"))
        .isEmpty();
    assertThat(rows("importRows", Map.of("recordId", ID), "{\"items\":[],\"totalElements\":0}"))
        .isEmpty();
    assertThat(requests.getLast()).containsEntry("section", "sample");
    assertThat(
            rows(
                "programmeVersions",
                Map.of("programmeVersionId", ID, "versionTab", "active", "search", " "),
                "{\"items\":[],\"totalElements\":0}"))
        .isEmpty();
  }

  @Test
  void resolvesUnitTreeAndRejectsInvalidPages() {
    String child = "{\"items\":[{\"name\":\"Computing\",\"parentId\":\"" + ID + "\"}]}";
    assertThat(
            rows(
                "programmes",
                Map.of("ownerId", ID),
                child,
                "{\"items\":[{\"name\":\"Science\"}]}",
                "{\"items\":[],\"totalElements\":0}"))
        .isEmpty();
    assertThatThrownBy(() -> rows("academicUnits", Map.of("parentId", ID), child, child))
        .isInstanceOf(IllegalStateException.class);
    assertThatThrownBy(() -> rows("applications", Map.of("programmeId", ID), "{\"items\":[{}]}"))
        .isInstanceOf(IllegalArgumentException.class);
    for (String key : List.of("page", "size", "url", "rows", "sql", "filter.bad path"))
      assertThatThrownBy(() -> rows("payments", Map.of(key, "bad")))
          .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> rows("payments", Map.of("match", "privateField", "contains", "x")))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> rows("entries", Map.of()))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> rows("entries", Map.of("recordId", "../bad")))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> rows("payments", Map.of(), "{\"totalElements\":5001}"))
        .hasMessageContaining("5,000");
    String first = "{\"items\":[{\"id\":\"1\",\"paymentNumber\":\"A\"}],\"totalElements\":2}";
    for (String bad :
        List.of(
            "{}",
            "{\"items\":{},\"totalElements\":2}",
            "{\"items\":[],\"totalElements\":2}",
            first,
            "{\"items\":[{}],\"totalElements\":2}",
            first.replace(":2", ":3")))
      assertThatThrownBy(() -> rows("payments", Map.of(), first, bad))
          .isInstanceOf(IllegalStateException.class);
    assertThatThrownBy(() -> rows("payments", Map.of(), first.replace(":2", ":0")))
        .isInstanceOf(IllegalStateException.class);
  }

  @Test
  void fixedSourcesOnlyProjectPermittedFields() {
    assertThat(
            rows(
                "paymentMethods",
                Map.of("filter.method", "IV", "search", "iveri"),
                """
      {"active":["IVERI"],"available":["IVERI"],"configured":["ECOCASH"],"methods":{"IVERI":{"secret":"never"}}}
      """))
        .containsExactly(List.of("IVERI", "true", "false", "true"));
    String email = "{\"channel\":\"EMAIL\"}";
    assertThat(
            rows(
                "channels",
                Map.of("match", "channel", "contains", "email"),
                email,
                "{\"channel\":\"SMS\"}"))
        .hasSize(1);
    assertThat(rows("channels", Map.of("filter.channel", "SMS"), email, email)).isEmpty();
    assertThat(
            rows(
                "activeRoles",
                Map.of("recordId", ID),
                """
    {"grants":[{"roleName":"A"},{"roleName":"A"}]}
    """))
        .hasSize(1);
    assertThat(
            rows(
                "qualificationResults",
                Map.of("recordId", ID, "sittingId", ID),
                """
    {"workspace":{"application":{"applicationNumber":"APP-1"},"qualifications":[{},{"id":"%s","results":[{"mark":0}]}]}}
    """
                    .formatted(ID)))
        .containsExactly(List.of("", "", "0", "", ""));
  }

  @Test
  void dashboardAndPaymentCriteriaUseServerRecords() {
    assertThat(
            rows(
                "financeQueues",
                Map.of("search", "payments"),
                "{\"pricingAttention\":1}",
                "{\"pendingApproval\":5}",
                "{\"pending\":0,\"unratedPayments\":3,\"draftCreditNotes\":2}"))
        .containsExactly(List.of("Unrated payments", "3"));
    String payments =
        """
       {"items":[{"paidAt":"2027-01-01T22:00:00Z","paymentNumber":"A","paymentChannel":"CASH"},
          {"paidAt":"2027-01-02T22:00:00Z","paymentNumber":"B","paymentChannel":"CASH"},
          {"paidAt":"2027-01-01T21:00:00Z","paymentNumber":"C","paymentChannel":"CASH"},
          {"paidAt":"2027-01-02T08:00:00Z","paymentNumber":"D","paymentChannel":"CARD"}],"totalElements":4}
       """;
    assertThat(
            rows(
                "payments",
                Map.of(
                    "paidFrom", "2027-01-02", "paidUntil", "2027-01-02", "paymentChannel", "CASH"),
                payments))
        .extracting(r -> r.get(0))
        .containsExactly("A");
    assertThat(rows("payments", Map.of("paidFrom", "2027-01-02"), payments)).hasSize(3);
    assertThat(rows("payments", Map.of("paidUntil", "2027-01-01"), payments)).hasSize(1);
    assertThatThrownBy(
            () ->
                rows(
                    "payments",
                    Map.of("paidFrom", "2027-01-02", "paidUntil", "2027-01-01"),
                    payments))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void diningReceivesTheSelectedPeriodAndBoundaries() {
    var period =
        Map.of(
            "academicPeriodId",
            ID,
            "academicPeriodCode",
            "2027-1",
            "startDate",
            "2027-01-01",
            "endDate",
            "2027-05-30");
    assertThat(
            rows(
                "sessions",
                period,
                "{\"items\":[{\"code\":\"2027-1\"}]}",
                "{\"items\":[],\"totalElements\":0}"))
        .isEmpty();
    assertThat(requests.getLast()).containsAllEntriesOf(period);
  }

  @Test
  void invoiceSelectionRequiresSavedIdentifiersAndNeverPrintsRawKeys() throws Exception {
    String ids = ID + "," + UUID.randomUUID();
    String page = "{\"items\":[{\"eventNumber\":\"BILL-1\"}],\"totalElements\":1}";
    var output = fixture(page).render(actor, "table-invoiceEvents", Map.of("ids", ids), i -> {});
    assertThat(requests.getFirst()).containsEntry("ids", ids);
    try (var pdf = Loader.loadPDF(output.pdf())) {
      assertThat(new PDFTextStripper().getText(pdf)).contains("BILL-1").doesNotContain(ID);
    }
    assertThatThrownBy(() -> rows("invoiceEvents", Map.of(), page))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> rows("invoiceEvents", Map.of("ids", "anything"), page))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(
            () ->
                rows(
                    "invoiceEvents",
                    Map.of("ids", String.join(",", Collections.nCopies(101, ID))),
                    page))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
