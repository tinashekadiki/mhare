package zw.ac.uz.emhare.admissions.reporting.infrastructure.persistence;

import static org.assertj.core.api.Assertions.*;

import java.util.*;
import java.util.function.IntConsumer;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.*;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.server.ResponseStatusException;
import org.testcontainers.junit.jupiter.*;
import org.testcontainers.postgresql.PostgreSQLContainer;
import zw.ac.uz.emhare.common.report.ReportRuns;
import zw.ac.uz.emhare.common.security.EmhareCurrentUserResolver;

/**
 * @author Tinashe K
 */
@Testcontainers
class ReportRunsPostgresqlTest {
  @Container static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:18-alpine");

  private JwtAuthenticationToken staff() {
    return new JwtAuthenticationToken(
        Jwt.withTokenValue("token")
            .subject(UUID.randomUUID().toString())
            .header("alg", "none")
            .build());
  }

  @Test
  void retainsOneOwnedRunThroughRetryAndAllDownloads() throws Exception {
    var data =
        new DriverManagerDataSource(
            postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
    org.flywaydb.core.Flyway.configure().dataSource(data).load().migrate();
    var db = JdbcClient.create(data);
    var actor = staff();
    var denied = staff();
    var attempts = new java.util.concurrent.atomic.AtomicInteger();
    var service =
        new ReportRuns(db, new EmhareCurrentUserResolver()) {
          protected Map<String, String> catalogue(Authentication actor) {
            return Map.of("example", "Sample report");
          }

          protected Files render(
              UUID runId,
              Authentication user,
              String code,
              Map<String, String> params,
              IntConsumer progress) {
            if (attempts.incrementAndGet() == 1) throw new LimitExceeded("Narrow search.");
            if (!params.equals(Map.of("search", "A & B="))) throw new IllegalStateException();
            progress.accept(2);
            progress.accept(3);
            return new Files("report", new byte[] {1}, new byte[] {2}, new byte[] {3});
          }
        };
    service.configureProgress(new DataSourceTransactionManager(data));
    try {
      var job = service.start(actor, "example", Map.of("search", "A & B="));
      org.awaitility.Awaitility.await()
          .until(() -> service.status(actor, job.id()).state().equals("FAILED"));
      var second = service.retry(actor, job.id());
      org.awaitility.Awaitility.await()
          .until(() -> service.status(actor, second.id()).state().equals("SUCCEEDED"));
      assertThat(service.history(actor, 0, 10, "sample").totalElements()).isEqualTo(2);
      assertThat(service.history(denied, 0, 10, "").items()).isEmpty();
      assertThatThrownBy(() -> service.file(denied, second.id(), "pdf"))
          .isInstanceOf(ResponseStatusException.class);
      assertThat(service.file(actor, second.id(), "pdf").getBody()).containsExactly(1);
      assertThat(service.file(actor, second.id(), "csv").getBody()).containsExactly(2);
      assertThat(service.file(actor, second.id(), "xlsx").getBody()).containsExactly(3);
      assertThatThrownBy(() -> service.retry(actor, second.id()))
          .isInstanceOf(IllegalArgumentException.class);
      assertThatThrownBy(() -> service.start(actor, "unknown", Map.of()))
          .isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
      db.sql("update report_runs set expires_at=now()").update();
      service.prune();
      assertThat(service.history(actor, 0, 10, "").items()).isEmpty();
    } finally {
      service.destroy();
    }
  }
}
