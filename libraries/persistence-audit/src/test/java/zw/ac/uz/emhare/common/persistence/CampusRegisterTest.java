package zw.ac.uz.emhare.common.persistence;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import java.time.LocalDate;
import java.util.*;
import org.junit.jupiter.api.Test;

/** Verifies the bounded campus query and projection contract. @author Tinashe K */
@SuppressWarnings("unchecked")
class CampusRegisterTest {
  private record Room(UUID id, String code) {}

  private final EntityManager manager = mock(EntityManager.class);
  private final TypedQuery<Long> count = mock(TypedQuery.class);
  private final UUID id = UUID.randomUUID();

  private CampusRegister<Room> rooms(Map<String, String> params) {
    return new CampusRegister<Room>(manager, params, Room.class, Room::code, "r.code")
        .columns("code", "name");
  }

  @Test
  void projectsOnlyDeclaredFieldsWithAnIdenticalEligibilityAndScopeForCountAndRows() {
    var period = UUID.randomUUID();
    var params =
        Map.of(
            "page",
            "2",
            "size",
            "12",
            "search",
            "west",
            "filter.code",
            "HALL",
            "academicPeriodId",
            period.toString(),
            "startDate",
            "2026-01-01",
            "endDate",
            "2026-05-30",
            "sort",
            "code",
            "direction",
            "desc",
            "ids",
            id.toString());
    TypedQuery<Object[]> choices = mock(TypedQuery.class);
    when(manager.createQuery(startsWith("select count(r)"), eq(Long.class))).thenReturn(count);
    when(manager.createQuery(startsWith("select r.id,r.code,h.name"), eq(Object[].class)))
        .thenReturn(choices);
    when(choices.getResultList())
        .thenReturn(List.<Object[]>of(new Object[] {id, "WEST-HALL", "Hall"}));
    when(count.getSingleResult()).thenReturn(25L);
    var result =
        rooms(params)
            .join("join r.hall h")
            .period("r.periodId")
            .dates("r.date")
            .lookup("r.open=true", "code")
            .lookupField("hall", "h.name")
            .page(true);
    assertThat(result.items())
        .isEqualTo(List.of(Map.of("id", id, "code", "WEST-HALL", "hall", "Hall")));
    assertThat(result.totalElements()).isEqualTo(25);
    for (var query : List.of(count, choices)) {
      verify(query).setParameter("academicPeriodId", period);
      verify(query).setParameter("startDate", LocalDate.of(2026, 1, 1));
      verify(query).setParameter("endDate", LocalDate.of(2026, 5, 30));
      verify(query).setParameter("ids", List.of(id));
      verify(query).setParameter("term0", "%west%");
      verify(query).setParameter("term1", "%hall%");
    }
    verify(manager, times(2))
        .createQuery(
            argThat(
                (String query) ->
                    query.contains("join r.hall h")
                        && query.contains("r.open=true")
                        && query.contains("r.deletedAt is null")),
            any(Class.class));
    verify(choices).setFirstResult(24);
    verify(choices).setMaxResults(12);
  }

  @Test
  void mapsRegisterRowsAndReturnsNamedAggregatesWithoutLoadingTheEntireRegister() {
    TypedQuery<Room> select = mock(TypedQuery.class);
    TypedQuery<Object[]> totals = mock(TypedQuery.class);
    when(manager.createQuery(anyString(), eq(Room.class))).thenReturn(select);
    when(manager.createQuery(anyString(), eq(Long.class))).thenReturn(count);
    when(manager.createQuery(startsWith("select count(r),sum(r.capacity)"), eq(Object[].class)))
        .thenReturn(totals);
    when(totals.getSingleResult()).thenReturn(new Object[] {42L, 68});
    when(select.getResultList()).thenReturn(List.of(new Room(id, "WEST")));
    when(count.getSingleResult()).thenReturn(1L);
    var result =
        rooms(Map.of("id", id.toString())).metric("capacity", "sum(r.capacity)").summaryPage(false);
    assertThat(result.items()).isEqualTo(List.of("WEST"));
    assertThat(result.metrics()).isEqualTo(Map.of("total", 42L, "capacity", 68L));
    assertThat(result.totalElements()).isOne();
    verify(select).setParameter("id", id);
    verify(select).setFirstResult(0);
    verify(select).setMaxResults(25);
  }

  @Test
  void rejectsInvalidAndOverlargeLookupRequestsBeforeQueryExecution() {
    assertThatIllegalArgumentException().isThrownBy(() -> rooms(Map.of()).page(true));
    assertThatIllegalArgumentException()
        .isThrownBy(() -> rooms(Map.of("ids", (id + ",").repeat(101))).page(false));
    assertThatIllegalArgumentException().isThrownBy(() -> rooms(Map.of("size", "101")).page(false));
    verifyNoInteractions(manager);
  }
}
