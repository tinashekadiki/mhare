package zw.ac.uz.emhare.documentsreporting.document;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import java.util.function.IntConsumer;
import org.springframework.cloud.client.loadbalancer.LoadBalancerClient;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.databind.JsonNode;
import zw.ac.uz.emhare.common.report.*;
import zw.ac.uz.emhare.common.report.ReportHeader.*;

/**
 * Report definitions use fixed, permission-checked owner APIs. No client-supplied rows or
 * URLs. @author Tinashe K
 */
@Service
public class ModuleReportService {
  private record Definition(
      String title, String service, String grants, List<String> paths, String columns) {}

  private static Definition overview(String title, String service, String grants, String... paths) {
    return new Definition(title + " overview", service, grants, List.of(paths), "");
  }

  private static final Map<String, Definition> standard =
      Map.ofEntries(
          Map.entry(
              "core",
              overview(
                  "Core and Identity",
                  "core-identity",
                  "CORE_AUDIT_READ",
                  "core/reports/overview",
                  "core/workflows/tasks/counts")),
          Map.entry(
              "academic-setup",
              overview(
                  "Academic Setup",
                  "academic-setup",
                  "ACADEMIC_SETUP_*|ACADEMIC_REGISTRATION_RULE_*",
                  "academic/overview")),
          Map.entry(
              "finance",
              overview(
                  "Finance",
                  "finance",
                  "FINANCE_FEE_CATALOGUE_READ FINANCE_BILLING_READ FINANCE_COLLECTIONS_READ FINANCE_STUDENT_ACCOUNT_READ",
                  "finance/fee-catalogues/counts",
                  "finance/billing/counts",
                  "finance/collections/counts",
                  "finance/collections/accounts/count")),
          Map.entry(
              "balances",
              new Definition(
                  "Student balances",
                  "finance",
                  "FINANCE_STUDENT_ACCOUNT_READ",
                  List.of("finance/collections/accounts"),
                  "studentNumber accountNumber status baseBalance")),
          Map.entry(
              "payments",
              new Definition(
                  "Payment reconciliation",
                  "finance",
                  "FINANCE_COLLECTIONS_READ",
                  List.of("finance/registers/payments"),
                  "paymentNumber studentNumber transactionCurrencyCode transactionAmount baseAmount ratingStatus reconciliationStatus reversed")),
          Map.entry(
              "student-records",
              overview(
                  "Student Records",
                  "student-records",
                  "STUDENT_RECORDS_CONVERSION_MANAGE STUDENT_RECORDS_REGISTRATION_MANAGE|STUDENT_RECORDS_REGISTRATION_ACADEMIC_REVIEW|STUDENT_RECORDS_AMENDMENT_REQUEST",
                  "student-records/reports/overview")),
          Map.entry(
              "assessment-results",
              overview(
                  "Assessment and Results",
                  "assessment-results",
                  "ASSESSMENT_RESULTS_OFFERING_READ ASSESSMENT_RESULTS_AMENDMENT_READ ASSESSMENT_RESULTS_BATCH_READ ASSESSMENT_RESULTS_DECISION_READ",
                  "assessment-results/reports/overview")),
          Map.entry(
              "exams-timetabling",
              overview(
                  "Exams and Timetabling",
                  "exams-timetabling",
                  "EXAMS_SETUP_READ EXAMS_RUN_READ EXAMS_INVIGILATION_READ",
                  "exams/setup/counts",
                  "timetabling/runs/summary",
                  "exams/invigilation/counts")),
          Map.entry(
              "accommodation",
              overview(
                  "Accommodation",
                  "accommodation",
                  "ACCOMMODATION_SETUP_READ ACCOMMODATION_OPERATION_READ",
                  "accommodation/setup/counts",
                  "accommodation/operations/counts")),
          Map.entry(
              "dining",
              overview(
                  "Dining",
                  "dining",
                  "DINING_SETUP_READ DINING_OPERATION_READ",
                  "dining/setup/counts",
                  "dining/operations/counts")),
          Map.entry(
              "documents",
              overview(
                  "Documents",
                  "documents-reporting",
                  "DOCUMENTS_OFFICIAL_READ",
                  "documents/uploads/counts",
                  "documents/counts")),
          Map.entry(
              "notifications",
              overview(
                  "Notifications",
                  "notifications",
                  "NOTIFICATIONS_NOTIFICATION_READ",
                  "notifications/summary")),
          Map.entry(
              "communications",
              new Definition(
                  "Editorial register",
                  "communications",
                  "COMMUNICATIONS_READ",
                  List.of("communications/editorial/items"),
                  "title kind workflowStatus publicationStatus versionNumber updatedAt")));
  private static final Map<String, Definition> definitions = new LinkedHashMap<>(standard);

  static {
    TableReports.entries.forEach(
        (code, entry) ->
            definitions.put(
                code,
                new Definition(
                    entry.title(),
                    entry.service(),
                    entry.grants(),
                    List.of(entry.path()),
                    String.join(" ", entry.columns()))));
  }

  public record TableOption(String title, String home, Map<String, String> columns) {}

  public Map<String, TableOption> tables(Authentication actor) {
    var result = new TreeMap<String, TableOption>();
    var allowed = catalogue(actor);
    TableReports.entries.forEach(
        (code, entry) -> {
          if (!allowed.containsKey(code)) return;
          var columns = new LinkedHashMap<String, String>();
          entry.columns().forEach(key -> columns.put(key, label(key)));
          result.put(code, new TableOption(entry.title(), "/operations/" + entry.home(), columns));
        });
    return result;
  }

  private final LoadBalancerClient discovery;
  private final Clock clock;
  private final RestClient client;

  public ModuleReportService(LoadBalancerClient discovery, Clock clock) {
    this.discovery = discovery;
    this.clock = clock;
    var factory = new org.springframework.http.client.SimpleClientHttpRequestFactory();
    factory.setConnectTimeout(5000);
    factory.setReadTimeout(30000);
    client = RestClient.builder().requestFactory(factory).build();
  }

  public Map<String, String> catalogue(Authentication actor) {
    var grants = actor.getAuthorities().stream().map(a -> a.getAuthority()).toList();
    var result = new TreeMap<String, String>();
    definitions.forEach(
        (code, definition) -> {
          if (grants.contains("ROLE_system-admin")
              || Arrays.stream(definition.grants.split(" "))
                  .allMatch(
                      group ->
                          Arrays.stream(group.split("[|]"))
                              .anyMatch(
                                  permission ->
                                      permission.endsWith("*")
                                          ? grants.stream()
                                              .anyMatch(
                                                  g ->
                                                      g.startsWith(
                                                          "PERM_"
                                                              + permission.substring(
                                                                  0, permission.length() - 1)))
                                          : grants.contains("PERM_" + permission))))
            result.put(code, definition.title);
        });
    return result;
  }

  JsonNode fetch(Authentication actor, String service, String path, Map<String, String> params) {
    var instance = Objects.requireNonNull(discovery.choose(service + "-service"));
    var uri = UriComponentsBuilder.fromUri(instance.getUri()).path("/api/" + path);
    params.forEach((key, value) -> uri.queryParam(key, "{" + key + "}"));
    return Objects.requireNonNull(
        client
            .get()
            .uri(uri.encode().buildAndExpand(params).toUri())
            .headers(
                h -> h.setBearerAuth(((JwtAuthenticationToken) actor).getToken().getTokenValue()))
            .retrieve()
            .body(JsonNode.class));
  }

  static String label(String key) {
    return switch (key) {
      case "baseBalance" -> "Balance (USD)";
      case "baseAmount" -> "Amount (USD)";
      case "transactionCurrencyCode" -> "Currency";
      case "transactionAmount" -> "Amount";
      case "reconciliationStatus" -> "Reconciliation";
      default -> {
        String words =
            key.replaceAll("([a-z])([A-Z])", "$1 $2")
                .replace('_', ' ')
                .replace('-', ' ')
                .strip()
                .toLowerCase(Locale.ENGLISH);
        yield words.isEmpty() ? "" : Character.toUpperCase(words.charAt(0)) + words.substring(1);
      }
    };
  }

  private static void metrics(String group, String name, JsonNode node, List<List<String>> rows) {
    if (node.isNumber()) rows.add(List.of(group, name, node.asString()));
    else if (node.isObject())
      node.properties()
          .forEach(
              e ->
                  metrics(
                      group,
                      name.isEmpty() ? label(e.getKey()) : name + " · " + label(e.getKey()),
                      e.getValue(),
                      rows));
    else if (node.isArray())
      for (var entry : node)
        if (entry.has("value"))
          metrics(
              group,
              name + " · " + entry.path("label").asString(entry.path("month").asString("")),
              entry.get("value"),
              rows);
  }

  public ReportRuns.Files render(
      Authentication actor, String code, Map<String, String> params, IntConsumer progress)
      throws IOException {
    var definition = definitions.get(code);
    var rows = new ArrayList<List<String>>();
    var fields = new ArrayList<Field>();
    var timestamp = clock.instant();
    List<String> headings;
    if (TableReports.entries.containsKey(code)) {
      headings =
          new TableReports(this, actor)
              .collect(TableReports.entries.get(code), params, fields, rows);
    } else if (definition.columns.isEmpty()) {
      headings = List.of("Section", "Measure", "Count");
      for (var path : definition.paths) {
        Map<String, String> query = Map.of();
        if (code.equals("student-records") && params.containsKey("academicPeriodId")) {
          String id = UUID.fromString(params.get("academicPeriodId")).toString();
          query = Map.of("academicPeriodId", id);
          var period =
              fetch(actor, "academic-setup", "academic/lookups/academicPeriods", Map.of("ids", id))
                  .path("items")
                  .get(0);
          fields.add(new Field("Academic period", period.path("code").asString()));
        }
        var result = fetch(actor, definition.service, path, query);
        var parts = path.split("/");
        metrics(label(parts[parts.length - 2]), result.isNumber() ? "Total" : "", result, rows);
      }
    } else {
      var table =
          new TableReports.Entry(
              definition.title,
              definition.service,
              definition.grants,
              definition.paths.getFirst(),
              code,
              List.of(definition.columns.split(" ")));
      headings =
          new TableReports(this, actor)
              .collect(table, Map.of("search", params.getOrDefault("search", "")), fields, rows);
    }
    var header =
        ReportHeader.snapshot(
            definition.title,
            headings.size() > 4 ? Orientation.LANDSCAPE : Orientation.PORTRAIT,
            timestamp,
            timestamp,
            fields);
    progress.accept(2);
    var pdf = new ByteArrayOutputStream();
    ReportPdf.write(
        header,
        pdf,
        writer ->
            writer.table(
                headings.stream()
                    .map(
                        h ->
                            new ReportPdf.Column(
                                h, h.equals("Measure") || h.equals("Title") ? 3 : 1))
                    .toList(),
                rows,
                List.of()));
    progress.accept(3);
    var excel = new ByteArrayOutputStream();
    ReportWorkbook.write(header, "Report", headings, rows, excel);
    var csv = new StringBuilder("\uFEFF");
    java.util.stream.Stream.concat(java.util.stream.Stream.of(headings), rows.stream())
        .forEach(
            row ->
                csv.append(
                        row.stream()
                            .map(ReportWorkbook::spreadsheetSafe)
                            .map(v -> "\"" + v.replace("\"", "\"\"") + "\"")
                            .collect(java.util.stream.Collectors.joining(",")))
                    .append("\r\n"));
    return new ReportRuns.Files(
        definition.title.toLowerCase(Locale.ROOT).replace(' ', '-')
            + "-"
            + timestamp.atZone(ZoneId.of("Africa/Harare")).toLocalDate(),
        pdf.toByteArray(),
        csv.toString().getBytes(StandardCharsets.UTF_8),
        excel.toByteArray());
  }
}
