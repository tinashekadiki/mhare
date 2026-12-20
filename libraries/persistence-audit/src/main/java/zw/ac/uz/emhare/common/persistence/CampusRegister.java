package zw.ac.uz.emhare.common.persistence;

import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import java.time.LocalDate;
import java.util.*;
import java.util.function.Function;

/**
 * Per-request query for campus operations, with server-defined paths for all columns and scopes.
 * Lookup projections are independent of full row views. Scope restrictions apply to summaries too.
 *
 * @author Tinashe K
 */
public final class CampusRegister<T> {
  private final EntityManager manager;
  private final Map<String, String> params;
  private final Class<T> entity;
  private final Function<T, ?> row;
  private final Map<String, List<String>> columns = new LinkedHashMap<>();
  private final Map<String, Object> bindings = new LinkedHashMap<>();
  private final Map<String, String> aggregates = new LinkedHashMap<>();
  private final Map<String, String> lookupFields = new LinkedHashMap<>();
  private final String order;
  private String from;
  private String eligible = "1=1";

  public record SummaryPage(List<?> items, long totalElements, Map<String, Long> metrics) {}

  public SummaryPage summaryPage(boolean projection) {
    var metrics = totals();
    Page rows = page(projection);
    return new SummaryPage(rows.items(), rows.totalElements(), metrics);
  }

  public CampusRegister<T> join(String join) {
    from = from.replace(" r where ", " r " + join + " where ");
    return this;
  }

  public record Page(List<?> items, long totalElements) {}

  public CampusRegister(
      EntityManager manager,
      Map<String, String> params,
      Class<T> entity,
      Function<T, ?> row,
      String order) {
    this.manager = manager;
    this.params = params;
    this.entity = entity;
    this.row = row;
    this.order = order;
    from = " from " + entity.getSimpleName() + " r where r.deletedAt is null";
    aggregates.put("total", "count(r)");
  }

  public CampusRegister<T> columns(String... names) {
    for (String name : names) column(name, "r." + name);
    return this;
  }

  public CampusRegister<T> column(String name, String... expressions) {
    columns.put(name, List.of(expressions));
    return this;
  }

  public CampusRegister<T> restrict(String predicate) {
    from += " and (" + predicate + ")";
    return this;
  }

  public CampusRegister<T> scope(String key, String predicate, Function<String, ?> conversion) {
    if (params.containsKey(key)) {
      bindings.put(key, conversion.apply(params.get(key)));
      restrict(predicate);
    }
    return this;
  }

  public CampusRegister<T> period(String path) {
    return scope("academicPeriodId", path + "=:academicPeriodId", UUID::fromString);
  }

  public CampusRegister<T> dates(String path) {
    return scope("startDate", path + ">=:startDate", LocalDate::parse)
        .scope("endDate", path + "<=:endDate", LocalDate::parse);
  }

  public CampusRegister<T> lookup(String predicate, String... names) {
    eligible = predicate;
    lookupFields.put("id", "r.id");
    for (String name : names) lookupFields.put(name, "r." + name);
    return this;
  }

  public CampusRegister<T> lookupField(String name, String expression) {
    lookupFields.put(name, expression);
    return this;
  }

  public CampusRegister<T> metric(String name, String expression) {
    aggregates.put(name, expression);
    return this;
  }

  public Map<String, Long> totals() {
    var query =
        manager.createQuery(
            "select " + String.join(",", aggregates.values()) + from, Object[].class);
    bindings.forEach(query::setParameter);
    Object[] cells = query.getSingleResult();
    var result = new LinkedHashMap<String, Long>();
    int index = 0;
    for (var name : aggregates.keySet()) result.put(name, ((Number) cells[index++]).longValue());
    return result;
  }

  public Page page(boolean lookup) {
    var page =
        RegisterQuery.page(
            Integer.parseInt(params.getOrDefault("page", "0")),
            Integer.parseInt(params.getOrDefault("size", "25")));
    scope("id", "r.id=:id", UUID::fromString);
    scope(
        "ids",
        "r.id in :ids",
        value -> {
          var ids = Arrays.stream(value.split(",")).map(UUID::fromString).toList();
          if (ids.size() > 100)
            throw new IllegalArgumentException("Request at most 100 identifiers.");
          return ids;
        });
    if (!lookup) {
      var result =
          new RegisterReader(manager).read(entity, from, bindings, columns, order, params, page);
      return new Page(result.stream().map(row).toList(), result.getTotalElements());
    }
    if (lookupFields.isEmpty())
      throw new IllegalArgumentException("Lookup not available for this register.");
    var criteria = RegisterQuery.hql(columns, params, order);
    var scope = from + " and (" + eligible + ")" + criteria.where();
    var count = manager.createQuery("select count(r)" + scope, Long.class);
    var select =
        manager.createQuery(
            "select " + String.join(",", lookupFields.values()) + scope + criteria.order(),
            Object[].class);
    for (Query q : List.of(count, select)) {
      bindings.forEach(q::setParameter);
      for (int i = 0; i < criteria.values().size(); i++)
        q.setParameter("term" + i, criteria.values().get(i));
    }
    select.setFirstResult(Math.toIntExact(page.getOffset()));
    select.setMaxResults(page.getPageSize());
    var rows =
        select.getResultList().stream()
            .map(
                cells -> {
                  var item = new LinkedHashMap<String, Object>();
                  int index = 0;
                  for (String name : lookupFields.keySet()) item.put(name, cells[index++]);
                  return item;
                })
            .toList();
    return new Page(rows, count.getSingleResult());
  }
}
