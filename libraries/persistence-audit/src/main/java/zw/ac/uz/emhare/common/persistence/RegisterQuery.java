package zw.ac.uz.emhare.common.persistence;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.data.domain.PageRequest;

/**
 * Only service-defined expressions can enter a query. Request values are always bound, including
 * literal percent and underscore characters. The first expression of each column is its sort key.
 *
 * @author Tinashe K
 */
public record RegisterQuery(String where, String order, List<String> values) {
  public static PageRequest page(int page, int size) {
    if (page < 0 || size < 1 || size > 100 || (long) page * size > Integer.MAX_VALUE) {
      throw new IllegalArgumentException("Use a nonnegative page and a size between 1 and 100.");
    }
    return PageRequest.of(page, size);
  }

  static RegisterQuery hql(
      Map<String, List<String>> columns, Map<String, String> parameters, String defaultOrder) {
    return build(columns, parameters, defaultOrder, false);
  }

  public static RegisterQuery sql(List<String> labels, Map<String, String> parameters) {
    var columns = new LinkedHashMap<String, List<String>>();
    for (int index = 0; index < labels.size(); index++) {
      columns.put(labels.get(index), List.of("c" + index));
    }
    return build(columns, parameters, "c0, c1", true);
  }

  private static RegisterQuery build(
      Map<String, List<String>> columns,
      Map<String, String> parameters,
      String defaultOrder,
      boolean sql) {
    String direction = parameters.getOrDefault("direction", "asc").toLowerCase(Locale.ROOT);
    if (!direction.equals("asc") && !direction.equals("desc")) {
      throw new IllegalArgumentException("Invalid register sort direction.");
    }
    String order = defaultOrder;
    if (parameters.containsKey("sort")) {
      order = column(columns, parameters.get("sort")).getFirst() + " " + direction;
    }
    StringBuilder where = new StringBuilder();
    List<String> values = new ArrayList<>();
    String search = parameters.getOrDefault("search", "").trim();
    if (!search.isEmpty()) {
      appendMatch(
          where,
          values,
          columns.values().stream().flatMap(List::stream).distinct().toList(),
          search,
          false,
          sql);
    }
    parameters.forEach(
        (key, value) -> {
          if (key.startsWith("filter.")) {
            String field = key.substring("filter.".length());
            var expressions = column(columns, field);
            if (!value.isBlank()) {
              appendMatch(
                  where,
                  values,
                  expressions,
                  value.trim(),
                  field.toLowerCase(Locale.ROOT).endsWith("status"),
                  sql);
            }
          }
        });
    return new RegisterQuery(
        where.toString(),
        " order by " + order + (sql ? ", report_id" : ", r.id"),
        List.copyOf(values));
  }

  private static List<String> column(Map<String, List<String>> columns, String key) {
    var expressions = columns.get(key);
    if (expressions == null)
      throw new IllegalArgumentException("Unsupported register column: " + key);
    return expressions;
  }

  public static String pattern(String value, boolean prefix) {
    return (prefix ? "" : "%")
        + value.toLowerCase(Locale.ROOT).replace("!", "!!").replace("%", "!%").replace("_", "!_")
        + "%";
  }

  private static void appendMatch(
      StringBuilder where,
      List<String> values,
      List<String> fields,
      String value,
      boolean prefix,
      boolean sql) {
    String parameter = sql ? "?" : ":term" + values.size();
    String type = sql ? "text" : "string";
    String pattern = pattern(value, prefix);
    for (int index = 0; index < (sql ? fields.size() : 1); index++) values.add(pattern);
    where.append(
        fields.stream()
            .map(
                field ->
                    "lower(cast(" + field + " as " + type + ")) like " + parameter + " escape '!'")
            .collect(Collectors.joining(" or ", " and (", ")")));
  }
}
