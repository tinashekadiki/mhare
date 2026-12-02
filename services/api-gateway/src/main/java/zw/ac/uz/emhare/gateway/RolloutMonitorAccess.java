package zw.ac.uz.emhare.gateway;

import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/** Limits the Test monitor to its signed-in catalogue read. @author Tinashe K */
final class RolloutMonitorAccess {
  private RolloutMonitorAccess() {}

  static boolean allowed(Authentication caller, String method, String path) {
    if (caller instanceof JwtAuthenticationToken jwt
        && "emhare-test-rollout-monitor".equals(jwt.getToken().getClaimAsString("azp"))) {
      return "GET".equals(method) && "/api/admissions/applications/start-options".equals(path);
    }
    return true;
  }
}
