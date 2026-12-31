package zw.ac.uz.emhare.coreidentity.audit;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import zw.ac.uz.emhare.coreidentity.rbac.domain.model.LoginEvent;
import zw.ac.uz.emhare.coreidentity.rbac.infrastructure.persistence.LoginEventRepository;
import zw.ac.uz.emhare.coreidentity.rbac.infrastructure.persistence.PlatformUserRepository;

/**
 * @author Tinashe K
 */
@Service
public class LoginFailureStore {
  private final LoginEventRepository logins;
  private final PlatformUserRepository users;
  private final JdbcClient database;

  public LoginFailureStore(
      LoginEventRepository logins, PlatformUserRepository users, JdbcClient database) {
    this.logins = logins;
    this.users = users;
    this.database = database;
  }

  public Optional<Instant> latest() {
    return database
        .sql(
            "select occurred_at from login_events where keycloak_event_id is not null order by occurred_at desc limit 1")
        .query((row, index) -> row.getTimestamp(1).toInstant())
        .optional();
  }

  @Transactional
  public void save(List<KeycloakLoginError> attempts) {
    // A rolling deployment may briefly run two pollers. Serialize only the local writes.
    database
        .sql(
            "select 1 from pg_advisory_xact_lock(hashtextextended('core-keycloak-login-errors',0))")
        .query(Integer.class)
        .single();
    var recorded =
        database
            .sql("select keycloak_event_id from login_events where keycloak_event_id in (:ids)")
            .param("ids", attempts.stream().map(KeycloakLoginError::id).toList())
            .query(String.class)
            .set();
    for (var attempt : attempts) {
      if (!recorded.add(attempt.id())) continue;
      var subject = attempt.subject();
      var user = subject == null ? null : users.findByKeycloakUserId(subject).orElse(null);
      logins.save(
          LoginEvent.failed(
              user,
              subject,
              attempt.id(),
              Instant.ofEpochMilli(attempt.time()),
              attempt.ipAddress()));
    }
    logins.flush();
  }
}
