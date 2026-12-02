package zw.ac.uz.emhare.common.security.permission;

import java.net.URI;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import org.springframework.http.HttpHeaders;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.client.RestClient;

/**
 * Reads permissions from Core Identity over HTTP, authenticating with the caller's own token.
 *
 * @author Tinashe K
 */
public class CoreIdentityPermissionSource implements EffectivePermissionSource {

  static final String ROLE_PERMISSION_MAP = "/api/core/authorization/role-permission-map";
  static final String EFFECTIVE_PERMISSIONS = "/api/core/authorization/effective-permissions";

  private final Supplier<URI> coreIdentity;
  private final RestClient restClient;

  public CoreIdentityPermissionSource(Supplier<URI> coreIdentity, RestClient restClient) {
    this.coreIdentity = coreIdentity;
    this.restClient = restClient;
  }

  @Override
  public Map<String, Set<String>> rolePermissionMap(Jwt caller) {
    RolePermissionMap response =
        restClient
            .get()
            .uri(coreIdentity.get().resolve(ROLE_PERMISSION_MAP))
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + caller.getTokenValue())
            .retrieve()
            .body(RolePermissionMap.class);
    return response == null || response.roles() == null ? Map.of() : response.roles();
  }

  @Override
  public Set<String> userPermissions(Jwt caller) {
    EffectivePermissions response =
        restClient
            .get()
            .uri(coreIdentity.get().resolve(EFFECTIVE_PERMISSIONS))
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + caller.getTokenValue())
            .retrieve()
            .body(EffectivePermissions.class);
    return response == null || response.permissionCodes() == null
        ? Set.of()
        : response.permissionCodes();
  }

  /** Core's published role → permission map. */
  public record RolePermissionMap(String version, Map<String, Set<String>> roles) {}

  /** The caller's effective permission codes. */
  public record EffectivePermissions(Set<String> permissionCodes) {}
}
