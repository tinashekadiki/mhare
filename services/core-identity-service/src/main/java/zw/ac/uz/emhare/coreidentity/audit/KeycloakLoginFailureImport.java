package zw.ac.uz.emhare.coreidentity.audit;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import zw.ac.uz.emhare.coreidentity.integration.KeycloakIdentityProvisioningClient;

/**
 * @author Tinashe K
 */
@Component
// Opt in only after the realm stores LOGIN_ERROR and the service can read events.
@ConditionalOnProperty(name = "emhare.keycloak.login-failures.enabled", havingValue = "true")
public class KeycloakLoginFailureImport {
  private static final Logger LOG = LoggerFactory.getLogger(KeycloakLoginFailureImport.class);
  private static final int PAGE_SIZE = 100;
  private final KeycloakIdentityProvisioningClient source;
  private final LoginFailureStore store;
  private final String client;

  public KeycloakLoginFailureImport(
      KeycloakIdentityProvisioningClient source,
      LoginFailureStore store,
      @Value("${EMHARE_WEB_CLIENT_ID:emhare-web}") String client) {
    this.source = source;
    this.store = store;
    this.client = client;
  }

  @Scheduled(initialDelay = 30000, fixedDelay = 30000)
  public void poll() {
    try {
      importThrough(Instant.now().minusSeconds(5));
    } catch (RuntimeException failure) {
      LOG.warn(
          "Keycloak failed sign-in import unavailable ({}). Will retry.",
          failure.getClass().getSimpleName());
    }
  }

  void importThrough(Instant until) {
    // Replay the overlap for late commits. Keep the same inclusive bounds across pages.
    long start =
        store
            .latest()
            .map(time -> time.minusSeconds(120))
            .orElse(until.minus(1, ChronoUnit.DAYS))
            .toEpochMilli();
    List<KeycloakLoginError> page;
    int offset = 0;
    do {
      page = source.loginErrors(client, start, until.toEpochMilli(), offset, PAGE_SIZE);
      var attempts = page.stream().filter(event -> event.isAttemptFor(client)).toList();
      if (!attempts.isEmpty()) store.save(attempts);
      offset += page.size();
    } while (page.size() == PAGE_SIZE);
  }
}
