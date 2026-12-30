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

  /** Core's current effective grants for the caller, including partially projected users. */
  Set<String> userPermissions(Jwt caller);
}
