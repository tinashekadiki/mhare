package zw.ac.uz.emhare.common.security.permission;

import java.util.Map;
import java.util.Set;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * Where a service learns which permissions a caller has. Core Identity is the authority; services
 * use the HTTP implementation, and Core uses a local one.
 *
 * @author Tinashe K
 */
public interface EffectivePermissionSource {

  /** Each published eMhare role's permission codes, keyed by role code. */
  Map<String, Set<String>> rolePermissionMap(Jwt caller);

  /**
   * The caller's effective permission codes, for tokens that carry no eMhare roles (for example
   * while the Keycloak projection is unavailable).
   */
  Set<String> userPermissions(Jwt caller);
}
