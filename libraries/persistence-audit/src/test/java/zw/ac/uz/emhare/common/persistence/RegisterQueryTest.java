package zw.ac.uz.emhare.common.persistence;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * @author Tinashe K
 */
class RegisterQueryTest {
  private final Map<String, List<String>> columns =
      Map.of(
          "name", List.of("r.name", "r.code"),
          "status", List.of("r.status"));

  @Test
  void combinesFiltersWithLiteralSearchAndStableSorting() {
    var query =
        RegisterQuery.hql(
            columns,
            Map.of(
                "search", " He%_! ", "filter.status", "ACT", "sort", "name", "direction", "desc"),
            "r.code");
    assertTrue(query.where().contains("cast(r.code as string)"));
    assertFalse(query.where().contains("He%"));
    assertEquals(List.of("%he!%!_!!%", "act%"), query.values());
    assertEquals(" order by r.name desc, r.id", query.order());
    assertEquals(" order by r.code, r.id", RegisterQuery.hql(columns, Map.of(), "r.code").order());
  }

  @Test
  void rejectsUnsupportedFieldsAndInvalidBounds() {
    for (var invalid :
        List.of(
            Map.of("sort", "r.password"),
            Map.of("direction", "drop"),
            Map.of("filter.name;--", "x"))) {
      assertThrows(
          IllegalArgumentException.class, () -> RegisterQuery.hql(columns, invalid, "r.id"));
    }
    assertThrows(IllegalArgumentException.class, () -> RegisterQuery.page(-1, 10));
    assertThrows(IllegalArgumentException.class, () -> RegisterQuery.page(0, 0));
    assertThrows(IllegalArgumentException.class, () -> RegisterQuery.page(0, 101));
    assertThrows(IllegalArgumentException.class, () -> RegisterQuery.page(Integer.MAX_VALUE, 100));
  }

  @Test
  void ignoresBlankFiltersAndBindsEveryJdbcParameter() {
    var query =
        RegisterQuery.sql(
            List.of("Student number", "Status"),
            Map.of("filter.Status", "  ", "search", "Alice"));
    assertEquals(List.of("%alice%", "%alice%"), query.values());
    assertEquals(" order by c0, c1, report_id", query.order());
  }

  @Test
  void sqlUsesOnlyGeneratedColumnAliases() {
    var query =
        RegisterQuery.sql(
            List.of("Student number", "Status"),
            Map.of("filter.Student number", "R1", "sort", "Status"));
    assertTrue(query.where().contains("cast(c0 as text)"));
    assertEquals(List.of("%r1%"), query.values());
    assertEquals(" order by c1 asc, report_id", query.order());
  }

  @Test
  @SuppressWarnings("unchecked")
  void appliesSameScopeToCountAndContentIncludingAnEmptyPage() {
    var manager = mock(EntityManager.class);
    var reader = new RegisterReader(manager);
    TypedQuery<Long> count = mock(TypedQuery.class);
    TypedQuery<String> data = mock(TypedQuery.class);
    when(manager.createQuery(anyString(), eq(Long.class))).thenReturn(count);
    when(manager.createQuery(anyString(), eq(String.class))).thenReturn(data);
    when(count.getSingleResult()).thenReturn(42L);
    when(data.getResultList()).thenReturn(List.of());
    var result =
        reader.read(
            String.class,
            "from Student r where r.type=:type",
            Map.of("type", "LOCAL"),
            columns,
            "r.name",
            Map.of("filter.name", "XYZ"),
            RegisterQuery.page(2, 25));
    assertEquals(42L, result.getTotalElements());
    assertTrue(result.isEmpty());
    verify(data).setFirstResult(50);
    verify(data).setMaxResults(25);
    for (var statement : List.of(count, data)) {
      verify(statement).setParameter("type", "LOCAL");
      verify(statement).setParameter("term0", "%xyz%");
    }
  }
}
