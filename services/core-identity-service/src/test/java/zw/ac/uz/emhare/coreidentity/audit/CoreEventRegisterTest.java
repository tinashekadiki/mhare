package zw.ac.uz.emhare.coreidentity.audit;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import zw.ac.uz.emhare.common.persistence.RegisterReader;
import zw.ac.uz.emhare.coreidentity.api.controller.CoreEventRegisterController;
import zw.ac.uz.emhare.coreidentity.audit.domain.model.AuditEvent;
import zw.ac.uz.emhare.coreidentity.rbac.domain.model.LoginEvent;
import zw.ac.uz.emhare.coreidentity.rbac.domain.model.LoginOutcome;

/**
 * @author Tinashe K
 */
class CoreEventRegisterTest {
  private final RegisterReader reader = mock(RegisterReader.class);
  private final CoreEventRegisterController controller =
      new CoreEventRegisterController(new CoreEventRegister(reader));

  @Test
  void searchesSystemActivityBeyondRecentHistoryAndExcludesJsonSnapshots() {
    var page = PageRequest.of(10, 25);
    var event =
        new AuditEvent(
            null,
            "GRANT",
            "ROLE",
            UUID.randomUUID(),
            "Granted role",
            "secret-before",
            "secret-after",
            Instant.now());
    var params =
        Map.of(
            "page",
            "10",
            "filter.actorUserId",
            "System",
            "search",
            "role",
            "sort",
            "summary",
            "direction",
            "desc");
    when(reader.read(
            eq(AuditEvent.class),
            eq("from AuditEvent r where r.deletedAt is null"),
            eq(Map.of()),
            argThat(
                columns ->
                    columns.get("actorUserId").getFirst().contains("System")
                        && !columns.containsKey("beforeJson")),
            eq("r.occurredAt desc"),
            eq(params),
            eq(page)))
        .thenReturn(new PageImpl<>(List.of(event), page, 320));
    var rows = controller.auditEvents(params);
    assertThat(rows.totalElements()).isEqualTo(320);
    var row = rows.items().getFirst();
    assertThat(row.actorUserId()).isNull();
    assertThat(row.summary()).isEqualTo("Granted role");
    assertThat(row.toString()).doesNotContain("secret");
  }

  @Test
  void filtersLoginEventsUsingOnlyDisplayedColumns() {
    var params = Map.of("size", "20", "filter.outcome", "FAILURE", "sort", "ipAddress");
    var page = PageRequest.of(0, 20);
    var event =
        new LoginEvent(
            null,
            UUID.randomUUID(),
            "staff",
            "staff@example.test",
            "127.0.0.1",
            "secret-agent",
            "session",
            LoginOutcome.FAILURE);
    when(reader.read(
            eq(LoginEvent.class),
            eq("from LoginEvent r where r.deletedAt is null"),
            eq(Map.of()),
            argThat(
                columns ->
                    columns
                        .keySet()
                        .equals(
                            java.util.Set.of(
                                "username", "email", "ipAddress", "outcome", "occurredAt"))),
            eq("r.occurredAt desc"),
            eq(params),
            eq(page)))
        .thenReturn(new PageImpl<>(List.of(event), page, 180));
    var rows = controller.loginEvents(params);
    assertThat(rows.totalElements()).isEqualTo(180);
    var row = rows.items().getFirst();
    assertThat(row.username()).isEqualTo("staff");
    assertThat(row.outcome()).isEqualTo(LoginOutcome.FAILURE);
    assertThat(row.toString()).doesNotContain("secret-agent");
  }

  @Test
  void rejectsOversizeQueriesBeforeReadingActivity() {
    assertThatThrownBy(() -> controller.auditEvents(Map.of("size", "101")))
        .isInstanceOf(IllegalArgumentException.class);
    verifyNoInteractions(reader);
  }
}
