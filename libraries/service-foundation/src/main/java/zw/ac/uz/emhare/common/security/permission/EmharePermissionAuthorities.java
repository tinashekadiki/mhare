package zw.ac.uz.emhare.common.security.permission;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * Naming rules shared by the token, the permission authorities, and Keycloak.
 *
 * @author Tinashe K
 */
public final class EmharePermissionAuthorities {

  /**
   * Spring authority prefix for an assignable permission, e.g. {@code
   * PERM_FINANCE_FEE_STRUCTURE_READ}.
   */
  public static final String PREFIX = "PERM_";

  /** Keycloak client that holds eMhare roles (and their permission composites). */
  public static final String AUTHORIZATION_CLIENT = "emhare-authorization";

  /**
   * Keycloak client-role prefix for an eMhare role bundle, e.g. {@code
   * emhare-role-admissions-officer}.
   */
  public static final String ROLE_PREFIX = "emhare-role-";

  private EmharePermissionAuthorities() {}

  public static String authority(String permissionCode) {
    return PREFIX + permissionCode;
  }

  /**
   * eMhare role codes the token carries as {@code emhare-authorization} client roles, for example
   * {@code ADMISSIONS_OFFICER}. Permission composites never reach the token, only role names.
   */
  public static Set<String> roleCodes(Jwt jwt) {
    Set<String> roleCodes = new LinkedHashSet<>();
    if (!(jwt.getClaim("resource_access") instanceof Map<?, ?> resourceAccess)) {
      return roleCodes;
    }
    if (!(resourceAccess.get(AUTHORIZATION_CLIENT) instanceof Map<?, ?> clientAccess)) {
      return roleCodes;
    }
    if (clientAccess.get("roles") instanceof Collection<?> roles) {
      for (Object role : roles) {
        if (role instanceof String name && name.startsWith(ROLE_PREFIX)) {
          roleCodes.add(
              name.substring(ROLE_PREFIX.length()).replace('-', '_').toUpperCase(Locale.ROOT));
        }
      }
    }
    return roleCodes;
  }

  public static boolean hasRealmRole(Jwt jwt, String roleName) {
    if (jwt.getClaim("realm_access") instanceof Map<?, ?> realmAccess
        && realmAccess.get("roles") instanceof Collection<?> roles) {
      return roles.contains(roleName);
    }
    return false;
  }
}
