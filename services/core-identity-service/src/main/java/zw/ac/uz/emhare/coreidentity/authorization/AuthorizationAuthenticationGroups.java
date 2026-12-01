package zw.ac.uz.emhare.coreidentity.authorization;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

/**
 * Extracts Keycloak group paths without expanding the shared current-user contract. @author Tinashe
 * K
 */
@Component
public class AuthorizationAuthenticationGroups {

  public Set<String> from(Authentication authentication) {
    Jwt jwt = jwt(authentication);
    if (jwt == null) {
      return Set.of();
    }
    Object claim = jwt.getClaim("groups");
    if (!(claim instanceof Collection<?> values)) {
      return Set.of();
    }
    Set<String> groups = new LinkedHashSet<>();
    values.stream()
        .filter(String.class::isInstance)
        .map(String.class::cast)
        .filter(value -> !value.isBlank())
        .forEach(groups::add);
    return Set.copyOf(groups);
  }

  private Jwt jwt(Authentication authentication) {
    if (authentication instanceof JwtAuthenticationToken token) {
      return token.getToken();
    }
    return authentication != null && authentication.getPrincipal() instanceof Jwt principal
        ? principal
        : null;
  }
}
