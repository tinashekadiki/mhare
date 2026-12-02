package zw.ac.uz.emhare.gateway;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

class RolloutMonitorAccessTest {
  private static JwtAuthenticationToken identity(String client) {
    return new JwtAuthenticationToken(
        Jwt.withTokenValue("fixture").header("alg", "RS256").claim("azp", client).build());
  }

  @Test
  void permitsOnlyTheCatalogueReadForTheMonitorAndPreservesOtherCallers() {
    String catalogue = "/api/admissions/applications/start-options";
    var monitor = identity("emhare-test-rollout-monitor");
    assertTrue(RolloutMonitorAccess.allowed(monitor, "GET", catalogue));
    assertFalse(RolloutMonitorAccess.allowed(monitor, "POST", catalogue));
    assertFalse(RolloutMonitorAccess.allowed(monitor, "GET", "/api/core/me"));
    assertTrue(RolloutMonitorAccess.allowed(identity("emhare-web"), "POST", "/api/admissions"));
    assertTrue(
        RolloutMonitorAccess.allowed(
            new TestingAuthenticationToken("user", "fixture"), "GET", "/api/core/me"));
  }
}
