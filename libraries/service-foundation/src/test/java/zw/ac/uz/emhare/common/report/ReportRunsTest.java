package zw.ac.uz.emhare.common.report;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.sql.*;
import java.util.*;
import java.util.function.IntConsumer;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.web.server.ResponseStatusException;
import zw.ac.uz.emhare.common.security.EmhareCurrentUserResolver;

/**
 * @author Tinashe K
 */
@SuppressWarnings({"unchecked", "rawtypes"})
class ReportRunsTest {
  @Test
  void checksScopeOnEveryReadAndHandlesUnavailableWorkers() throws Exception {
    var actor =
        new JwtAuthenticationToken(
            Jwt.withTokenValue("token")
                .subject(UUID.randomUUID().toString())
                .header("alg", "none")
                .build());
    var client = mock(JdbcClient.class);
    var sql = mock(JdbcClient.StatementSpec.class, RETURNS_SELF);
    when(client.sql(anyString())).thenReturn(sql);
    var id = UUID.randomUUID();
    var row = mock(ResultSet.class);
    when(row.getObject("id", UUID.class)).thenReturn(id);
    when(row.getString("report_code")).thenReturn("balances");
    when(row.getString("state")).thenReturn("FAILED");
    when(row.getString("filename")).thenReturn("report");
    when(row.getTimestamp(anyString())).thenReturn(new Timestamp(1));
    var records = mock(JdbcClient.MappedQuerySpec.class);
    when(sql.query(any(RowMapper.class)))
        .thenAnswer(
            call -> {
              ReportRuns.Job job = call.<RowMapper<ReportRuns.Job>>getArgument(0).mapRow(row, 0);
              when(records.optional()).thenReturn(Optional.of(job));
              when(records.list()).thenReturn(List.of(job));
              return records;
            });
    var totals = mock(JdbcClient.ResultQuerySpec.class);
    when(sql.query()).thenReturn(totals);
    when(totals.singleRow()).thenReturn(Map.of("matches", 1L, "active", 0L));
    var params = mock(JdbcClient.MappedQuerySpec.class);
    when(sql.query(String.class)).thenReturn(params);
    when(params.single()).thenReturn("search=A%26B", "", "");
    var file = mock(JdbcClient.MappedQuerySpec.class);
    when(sql.query(byte[].class)).thenReturn(file);
    when(file.optional()).thenReturn(Optional.of(new byte[] {1}));
    var catalogue = new HashMap<>(Map.of("balances", "Balances"));
    var runs =
        new ReportRuns(client, new EmhareCurrentUserResolver()) {
          protected Map<String, String> catalogue(Authentication auth) {
            return catalogue;
          }

          protected Files render(
              UUID runId,
              Authentication auth,
              String code,
              Map<String, String> filters,
              IntConsumer step) {
            if (filters.isEmpty()) throw new LimitExceeded("Narrow the filters.");
            if (!filters.equals(Map.of("search", "A&B"))) throw new IllegalStateException();
            step.accept(3);
            return new Files("balances", new byte[1], new byte[1], new byte[1]);
          }
        };
    runs.configureProgress(mock(PlatformTransactionManager.class));
    try {
      assertThat(runs.history(actor, 0, 25, "balances").items()).hasSize(1);
      assertThatThrownBy(() -> runs.start(actor, "other", Map.of()))
          .isInstanceOf(AccessDeniedException.class);
      assertThatThrownBy(() -> runs.start(actor, "balances", Map.of("search", "A".repeat(8200))))
          .isInstanceOf(IllegalArgumentException.class);
      assertThat(runs.retry(actor, id).id()).isEqualTo(id);
      verify(client, timeout(3000)).sql(startsWith("update report_runs set state='SUCCEEDED'"));
      runs.retry(actor, id);
      verify(client, timeout(3000)).sql(startsWith("update report_runs set state='FAILED'"));
      when(row.getString("state")).thenReturn("SUCCEEDED");
      assertThatThrownBy(() -> runs.retry(actor, id)).isInstanceOf(IllegalArgumentException.class);
      for (var format : List.of("pdf", "csv", "xlsx"))
        assertThat(runs.file(actor, id, format).getHeaders().getContentDisposition().getFilename())
            .isEqualTo("report." + format);
      assertThatThrownBy(() -> runs.file(actor, id, "txt"))
          .isInstanceOf(IllegalArgumentException.class);
      when(file.optional()).thenReturn(Optional.empty());
      assertThatThrownBy(() -> runs.file(actor, id, "pdf"))
          .isInstanceOf(ResponseStatusException.class);
      runs.prune();
      runs.destroy();
      assertThatThrownBy(() -> runs.start(actor, "balances", Map.of()))
          .isInstanceOf(ResponseStatusException.class);
      catalogue.clear();
      assertThat(runs.history(actor, 0, 25, "").items()).isEmpty();
      assertThatThrownBy(() -> runs.status(actor, id)).isInstanceOf(AccessDeniedException.class);
      assertThatThrownBy(() -> runs.status(null, id)).isInstanceOf(AccessDeniedException.class);
    } finally {
      runs.destroy();
    }
  }
}
