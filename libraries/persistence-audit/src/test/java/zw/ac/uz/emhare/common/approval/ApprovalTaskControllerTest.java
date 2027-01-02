package zw.ac.uz.emhare.common.approval;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.sql.*;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import zw.ac.uz.emhare.common.security.EmhareCurrentUserResolver;

/**
 * @author Tinashe K
 */
class ApprovalTaskControllerTest {
  private final NamedParameterJdbcTemplate database = mock(NamedParameterJdbcTemplate.class);
  private final UUID actor = UUID.randomUUID();

  private ApprovalTaskController queue() throws Exception {
    return new ApprovalTaskController(
        database,
        new EmhareCurrentUserResolver(),
        List.of((auth, params) -> params.put("scoped", true)),
        new ByteArrayResource("select 1".getBytes()));
  }

  private JwtAuthenticationToken staff(String subject, String... authorities) {
    return new JwtAuthenticationToken(
        Jwt.withTokenValue("token").header("alg", "test").subject(subject).build(),
        Arrays.stream(authorities).map(SimpleGrantedAuthority::new).toList());
  }

  @Test
  void requiresStableIdentityAndBoundedInput() throws Exception {
    var controller = queue();
    var auth = staff(actor.toString(), "ROLE_staff");
    assertThatThrownBy(() -> controller.list(null, 0, 5, ""))
        .isInstanceOf(AccessDeniedException.class);
    assertThatThrownBy(() -> controller.list(staff("bad"), 0, 5, ""))
        .isInstanceOf(AccessDeniedException.class);
    for (var bounds : List.of(new int[] {-1, 1}, new int[] {0, 0}, new int[] {0, 26}))
      assertThatThrownBy(() -> controller.list(auth, bounds[0], bounds[1], ""))
          .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> controller.list(auth, 0, 5, "x".repeat(201)))
        .isInstanceOf(IllegalArgumentException.class);
    assertThat(controller.list(auth, 0, 5, "").items()).isEmpty();
    verifyNoInteractions(database);
  }

  @Test
  void usesOnlyDecisionAuthoritiesAndKeepsCountsOnEmptyPages() throws Exception {
    var rows = mock(ResultSet.class);
    var id = UUID.randomUUID();
    when(rows.next()).thenReturn(true, true, false, true, false);
    when(rows.getObject("id", UUID.class)).thenReturn(id, id).thenReturn(null);
    when(rows.getTimestamp("requested_at")).thenReturn(Timestamp.from(Instant.EPOCH));
    when(rows.getLong("total")).thenReturn(2L);
    when(rows.getLong("pending")).thenReturn(4L);
    when(database.query(anyString(), anyMap(), any(ResultSetExtractor.class)))
        .thenAnswer(
            call -> {
              Map<String, Object> parameters = call.getArgument(1);
              assertThat(parameters)
                  .containsEntry("permissions", List.of("APPROVE"))
                  .containsEntry("scoped", true)
                  .containsEntry("actor", actor)
                  .containsEntry("override", false)
                  .containsEntry("search", "role");
              return call.<ResultSetExtractor<?>>getArgument(2).extractData(rows);
            });
    var auth = staff(actor.toString(), "PERM_APPROVE", "ROLE_admin");
    var page = queue().list(auth, 0, 2, " role ");
    assertThat(page.items()).hasSize(2);
    assertThat(page.items().getFirst().id()).isEqualTo(id);
    assertThat(queue().list(auth, 1, 2, "role"))
        .isEqualTo(new ApprovalTaskController.Page(List.of(), 2, 4));
  }
}
