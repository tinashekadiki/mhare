package zw.ac.uz.emhare.testsupport.security;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/** Executes a service test under a JWT realm identity and restores the caller. @author Tinashe K */
public final class WorkflowTestAuthentication {
  private WorkflowTestAuthentication() {}

  public static void asRealmUser(UUID actor, String realmRole, Runnable action) {
    var previous = SecurityContextHolder.getContext();
    var context = SecurityContextHolder.createEmptyContext();
    var token =
        Jwt.withTokenValue("test")
            .header("alg", "test")
            .subject(actor.toString())
            .claim("realm_access", Map.of("roles", List.of(realmRole)))
            .build();
    context.setAuthentication(new JwtAuthenticationToken(token, List.of()));
    SecurityContextHolder.setContext(context);
    try {
      action.run();
    } finally {
      SecurityContextHolder.setContext(previous);
    }
  }
}
