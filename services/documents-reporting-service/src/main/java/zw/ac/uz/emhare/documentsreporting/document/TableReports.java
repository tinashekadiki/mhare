package zw.ac.uz.emhare.documentsreporting.document;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import org.springframework.core.io.ClassPathResource;
import org.springframework.security.core.Authentication;
import tools.jackson.databind.JsonNode;
import zw.ac.uz.emhare.common.report.ReportHeader.Field;

/** Server-owned register paths, permissions, filters and export projections. @author Tinashe K */
final class TableReports {
  record Entry(
      String title,
      String service,
      String grants,
      String path,
      String home,
      List<String> columns) {}

  static final Map<String, Entry> entries = read();

  private static Map<String, Entry> read() {
    var entries = new LinkedHashMap<String, Entry>();
    try (var stream = new ClassPathResource("table-reports.txt").getInputStream()) {
      String[] group = {};
      for (String line :
          new String(stream.readAllBytes(), StandardCharsets.UTF_8).lines().toList()) {
        if (line.startsWith("#")) continue;
        if (line.startsWith("[")) {
          group = line.substring(1, line.length() - 1).split(";");
          continue;
        }
        var parts = line.split(";");
        var resource = parts.length == 4 ? parts[3] : parts[0];
        var path = group[1] + (resource.equals(".") ? "" : "/" + resource);
        var entry =
            new Entry(parts[1], group[0], group[2], path, group[3], List.of(parts[2].split(" ")));
        if (entries.put("table-" + parts[0], entry) != null)
          throw new IllegalStateException("Duplicate register " + parts[0]);
      }
      return Map.copyOf(entries);
    } catch (IOException error) {
      throw new UncheckedIOException(error);
    }
  }

  private static final Set<String> FILTERS =
      Set.of(
          "search",
          "status",
          "studentNumber",
          "category",
          "applicationStatus",
          "stage",
          "outcome",
          "queue",
          "active",
          "archived",
          "deleted",
          "level",
          "application",
          "rating",
          "priceStatus",
          "reversed",
          "kind",
          "workflowStatus",
          "publicationStatus",
          "type",
          "sort",
          "direction",
          "verificationStatus",
          "summary",
          "parentId",
          "userId",
          "ownerId",
          "programmeId",
          "academicUnitId",
          "intakeId",
          "academicYearId",
          "academicPeriodId",
          "academicPeriodCode",
          "startDate",
          "endDate",
          "excludeStatus",
          "programmeVersionId",
          "structureId",
          "lookupSetId",
          "registrationPeriodId",
          "recordId",
          "id",
          "applicationTypeId",
          "academicPeriodTypeId",
          "programmeLevelId",
          "root",
          "rootOnly",
          "current",
          "currentOnly",
          "versionTab",
          "sittingId");
  private static final Map<String, String> LOOKUPS =
      Map.of(
          "academicPeriodId",
          "academicPeriods",
          "academicYearId",
          "academicYears",
          "ownerId",
          "academicUnits",
          "academicUnitId",
          "academicUnits",
          "programmeId",
          "programmes",
          "intakeId",
          "intakes");
  private final ModuleReportService reports;
  private final Authentication actor;

  TableReports(ModuleReportService reports, Authentication actor) {
    this.reports = reports;
    this.actor = actor;
  }

  private String scopeLabel(String type, String id) {
    var lookup = LOOKUPS.get(type);
    if (lookup == null) return "Selected record";
    var item =
        reports
            .fetch(actor, "academic-setup", "academic/lookups/" + lookup, Map.of("ids", id))
            .path("items")
            .get(0);
    if (lookup.equals("academicUnits")) {
      var labels = new LinkedList<String>();
      var seen = new HashSet<String>();
      while (true) {
        labels.addFirst(item.required("name").asString());
        var parent = item.path("parentId").asString("");
        if (parent.isEmpty()) return String.join(" / ", labels);
        if (!seen.add(parent)) throw new IllegalStateException("Circular Unit hierarchy");
        item =
            reports
                .fetch(
                    actor,
                    "academic-setup",
                    "academic/lookups/academicUnits",
                    Map.of("ids", parent))
                .path("items")
                .get(0);
      }
    }
    String name = (item.path("code").asString("") + " " + item.path("name").asString("")).strip();
    if (name.isBlank()) throw new IllegalArgumentException("Unavailable filter");
    return name;
  }

  List<String> collect(
      Entry entry, Map<String, String> params, List<Field> fields, List<List<String>> rows) {
    var query = new TreeMap<String, String>();
    var path = entry.path;
    var columns = entry.columns;
    boolean payments = path.equals("finance/registers/payments");
    LocalDate from = null, until = null;
    String channel = null;
    var match = params.getOrDefault("match", "");
    var term = params.getOrDefault("contains", "").strip().toLowerCase(Locale.ROOT);
    if (!term.isEmpty()) {
      if (!columns.contains(match)) throw new IllegalArgumentException("Choose a report column.");
      fields.add(new Field(ModuleReportService.label(match), params.get("contains")));
    }
    if (entry == entries.get("table-invoiceEvents")) {
      String selected = params.getOrDefault("ids", "");
      var identifiers = selected.split(",");
      if (identifiers.length > 100) throw new IllegalArgumentException("Select up to 100 events.");
      for (var identifier : identifiers) UUID.fromString(identifier);
      query.put("ids", selected);
    }
    for (var param : params.entrySet()) {
      String key = param.getKey(), value = param.getValue().strip();
      if (value.isEmpty() || key.equals("match") || key.equals("contains")) continue;
      if (key.equals("ids") && query.containsKey(key)) continue;
      if (payments && Set.of("paidFrom", "paidUntil", "paymentChannel").contains(key)) {
        switch (key) {
          case "paidFrom" -> from = LocalDate.parse(value);
          case "paidUntil" -> until = LocalDate.parse(value);
          default -> channel = value;
        }
        fields.add(new Field(ModuleReportService.label(key), value));
        continue;
      }
      if (!FILTERS.contains(key) && !key.matches("filter[.][A-Za-z][A-Za-z0-9_]{0,63}"))
        throw new IllegalArgumentException("Unsupported filter");
      if (key.equals("sittingId")) continue;
      if (key.equals("recordId")) {
        path = path.replace("{recordId}", UUID.fromString(value).toString());
        continue;
      }
      if (key.equals("search") && entry.service.equals("communications")) key = "query";
      query.put(key, value);
      if (!Set.of("sort", "direction", "summary").contains(key)) {
        var label = key.replaceFirst("^filter[.]", "").replaceFirst("Id$", "");
        if (key.equals("parentId") && entry.path.endsWith("/academicUnits")) key = "academicUnitId";
        fields.add(
            new Field(
                key.equals("ownerId") ? "Unit" : ModuleReportService.label(label),
                !key.startsWith("filter.") && key.endsWith("Id")
                    ? scopeLabel(key, UUID.fromString(value).toString())
                    : value));
      }
    }
    if (from != null && until != null && until.isBefore(from))
      throw new IllegalArgumentException("Select an end date on or after the start date.");
    if (path.contains("{")) throw new IllegalArgumentException("Select a record.");
    if (entry.home.equals("catalogue-imports")) query.put("section", "sample");
    var fixed = singleResponse(entry, path, params, fields);
    if (fixed != null) {
      var search = query.getOrDefault("search", "").toLowerCase(Locale.ROOT);
      for (var item : fixed) {
        if (!term.isEmpty()
            && !item.path(match).asString("").toLowerCase(Locale.ROOT).contains(term)) continue;
        var row = columns.stream().map(k -> item.path(k).asString("")).toList();
        if (!String.join(" ", row).toLowerCase(Locale.ROOT).contains(search)) continue;
        if (query.entrySet().stream()
            .filter(e -> e.getKey().startsWith("filter."))
            .allMatch(
                e ->
                    item.path(e.getKey().substring(7))
                        .asString("")
                        .toLowerCase(Locale.ROOT)
                        .contains(e.getValue().toLowerCase(Locale.ROOT)))) rows.add(row);
      }
      return columns.stream().map(ModuleReportService::label).toList();
    }
    // The lifecycle queue accepts only pagination. Match its safe projected fields here.
    String localSearch =
        entry == entries.get("table-pendingLifecycle") ? query.remove("search") : null;
    query.put("size", "100");
    long expected = -1, read = 0;
    var ids = new HashSet<String>();
    for (int page = 0; ; page++) {
      query.put("page", Integer.toString(page));
      JsonNode result = reports.fetch(actor, entry.service, path, query);
      long count = result.path("totalElements").asLong(result.path("totalItems").asLong(-1));
      var items =
          result.has("content")
              ? result.get("content")
              : result.has("lines") ? result.get("lines") : result.path("items");
      if (count < 0 || !items.isArray() || expected >= 0 && count != expected)
        throw new IllegalStateException("Invalid register response");
      expected = count;
      for (var item : items) {
        read++;
        if (channel != null && !channel.equals(item.path("paymentChannel").asString(""))) continue;
        if (from != null || until != null) {
          var paid =
              Instant.parse(item.required("paidAt").asString())
                  .atZone(ZoneId.of("Africa/Harare"))
                  .toLocalDate();
          if (from != null && paid.isBefore(from) || until != null && paid.isAfter(until)) continue;
        }
        var id = item.path("id").asString("");
        if (!id.isBlank() && !ids.add(id))
          throw new IllegalStateException("Register changed during generation.");
        if (!term.isEmpty()
            && !item.path(match).asString("").toLowerCase(Locale.ROOT).contains(term)) continue;
        var row = columns.stream().map(k -> item.path(k).asString("")).toList();
        if (row.stream().allMatch(String::isBlank))
          throw new IllegalStateException("Missing register columns");
        if (localSearch == null
            || String.join(" ", row)
                .toLowerCase(Locale.ROOT)
                .contains(localSearch.toLowerCase(Locale.ROOT))) rows.add(row);
      }
      if (read == expected) break;
      if (items.isEmpty() || read > expected)
        throw new IllegalStateException("Incomplete register");
    }
    return columns.stream().map(ModuleReportService::label).toList();
  }

  private static JsonNode queue(String label, JsonNode counts, String measure) {
    return tools.jackson.databind.node.JsonNodeFactory.instance
        .objectNode()
        .put("label", label)
        .put("value", counts.required(measure).asLong());
  }

  private List<JsonNode> singleResponse(
      Entry entry, String path, Map<String, String> params, List<Field> fields) {
    if (path.endsWith("/effective-access")) {
      var grants = reports.fetch(actor, entry.service, path, Map.of()).required("grants");
      var seen = new HashSet<String>();
      var rows = new ArrayList<JsonNode>();
      for (var grant : grants) {
        var scope = grant.path("scopeId").asString("");
        String key =
            entry.columns.stream().map(k -> grant.path(k).asString("")).toList().toString() + scope;
        if (seen.add(key)) rows.add(grant);
      }
      return rows;
    }
    return switch (entry.home) {
      case "dashboard/finance" -> {
        var fees = reports.fetch(actor, entry.service, path, Map.of());
        var billing = reports.fetch(actor, entry.service, "finance/billing/counts", Map.of());
        var collections =
            reports.fetch(actor, entry.service, "finance/collections/counts", Map.of());
        yield List.of(
            queue("Pricing attention", fees, "pricingAttention"),
            queue("Billing approval", billing, "pendingApproval"),
            queue("Cash reconciliation", collections, "pending"),
            queue("Unrated payments", collections, "unratedPayments"),
            queue("Draft credit notes", collections, "draftCreditNotes"));
      }
      case "notification-defaults" ->
          List.of(
              reports.fetch(actor, entry.service, path, Map.of()),
              reports.fetch(actor, entry.service, "notifications/defaults/SMS", Map.of()));
      case "finance-defaults" -> {
        var settings = reports.fetch(actor, entry.service, path, Map.of());
        var rows = new ArrayList<JsonNode>();
        for (String method : List.of("IVERI", "ECOCASH", "ZIMSWITCH")) {
          var row =
              tools.jackson.databind.node.JsonNodeFactory.instance
                  .objectNode()
                  .put("method", method);
          for (String flag : List.of("active", "configured", "available")) {
            boolean enabled = false;
            for (var item : settings.required(flag))
              if (method.equals(item.asString())) enabled = true;
            row.put(flag, enabled);
          }
          rows.add(row);
        }
        yield rows;
      }
      case "admissions" -> {
        if (!entry.path.equals("admissions/work-items/{recordId}")) yield null;
        var workspace = reports.fetch(actor, entry.service, path, Map.of()).required("workspace");
        fields.add(
            new Field(
                "Application",
                workspace.required("application").required("applicationNumber").asString()));
        String id = UUID.fromString(params.get("sittingId")).toString();
        var sitting =
            workspace.required("qualifications").values().stream()
                .filter(q -> id.equals(q.path("id").asString("")))
                .findFirst()
                .orElseThrow();
        fields.add(
            new Field(
                "Sitting",
                sitting.path("level").asString("")
                    + " "
                    + sitting.path("yearWritten").asString("")));
        yield List.copyOf(sitting.required("results").values());
      }
      default -> null;
    };
  }
}
