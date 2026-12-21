package zw.ac.uz.emhare.admissions.reporting.application;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import zw.ac.uz.emhare.common.persistence.RegisterQuery;

/**
 * Generic tabular and chart contract shared by all admissions report families. @author Tinashe K
 */
public record AdmissionsOperationalReport(
    AdmissionsReportDefinition definition,
    Instant generatedAt,
    List<Metric> metrics,
    List<Column> columns,
    List<List<String>> rows,
    List<ChartPoint> chart,
    List<String> notes) {

  public AdmissionsOperationalReport {
    metrics = List.copyOf(metrics);
    columns = List.copyOf(columns);
    if (!(rows instanceof AdmissionsReportJobs.SnapshotRows))
      rows = rows.stream().map(List::copyOf).toList();
    chart = List.copyOf(chart);
    notes = List.copyOf(notes);
  }

  public record Results(
      AdmissionsReportDefinition definition,
      Instant generatedAt,
      List<Metric> metrics,
      List<Column> columns,
      List<List<String>> rows,
      List<ChartPoint> chart,
      List<String> notes,
      long totalElements) {}

  // Report cells are derived after grouping and cross-service outcome reconciliation.
  // Apply the grid controls to those cells without changing the official export.
  public Results page(Map<String, String> params) {
    var request =
        RegisterQuery.page(
            Integer.parseInt(params.getOrDefault("page", "0")),
            Integer.parseInt(params.getOrDefault("size", "25")));
    String direction = params.getOrDefault("direction", "asc");
    if (!List.of("asc", "desc").contains(direction))
      throw new IllegalArgumentException("Unsupported direction.");
    String term = params.getOrDefault("search", "").trim().toLowerCase(Locale.ROOT);
    var selected =
        rows.stream()
            .filter(
                row ->
                    term.isEmpty()
                        || row.stream()
                            .anyMatch(cell -> cell.toLowerCase(Locale.ROOT).contains(term)));
    for (var entry : params.entrySet()) {
      if (!entry.getKey().startsWith("filter.")) continue;
      int index = index(entry.getKey().substring(7));
      String needle = entry.getValue().trim().toLowerCase(Locale.ROOT);
      selected = selected.filter(row -> row.get(index).toLowerCase(Locale.ROOT).contains(needle));
    }
    var matching = selected.toList();
    var ordered = matching.stream();
    if (params.containsKey("sort")) {
      int index = index(params.get("sort"));
      Comparator<List<String>> comparator =
          Comparator.comparing(row -> row.get(index), AdmissionsOperationalReport::compareCells);
      ordered = ordered.sorted(direction.equals("desc") ? comparator.reversed() : comparator);
    }
    return new Results(
        definition,
        generatedAt,
        metrics,
        columns,
        ordered.skip(request.getOffset()).limit(request.getPageSize()).toList(),
        chart.stream().limit(25).toList(),
        notes,
        matching.size());
  }

  private int index(String key) {
    int value = Integer.parseInt(key);
    if (value < 0 || value >= columns.size())
      throw new IllegalArgumentException("Unknown report column.");
    return value;
  }

  private static int compareCells(String a, String b) {
    boolean numericA = a.matches("-?[0-9]+([.][0-9]+)?"),
        numericB = b.matches("-?[0-9]+([.][0-9]+)?");
    if (numericA && numericB)
      return new java.math.BigDecimal(a).compareTo(new java.math.BigDecimal(b));
    if (numericA != numericB) return numericA ? -1 : 1;
    return a.compareToIgnoreCase(b);
  }

  public record Metric(String label, String value) {}

  public record Column(String key, String label) {}

  public record ChartPoint(String label, long value, String series) {}
}
