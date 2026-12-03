package zw.ac.uz.emhare.coreidentity.api.controller;

import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import zw.ac.uz.emhare.common.security.permission.PermissionGroup;
import zw.ac.uz.emhare.common.security.permission.PermissionRisk;
import zw.ac.uz.emhare.common.security.permission.PublicEndpoint;
import zw.ac.uz.emhare.common.security.permission.RequiresPermission;
import zw.ac.uz.emhare.coreidentity.authorization.CorePermissionSource;
import zw.ac.uz.emhare.coreidentity.authorization.PermissionManifestCollector;
import zw.ac.uz.emhare.coreidentity.authorization.PermissionManifestCollector.CollectionResult;

/**
 * How services learn which permissions a caller has. Tokens carry only eMhare role codes; services
 * expand them here (and cache the answer) so tokens stay small.
 *
 * @author Tinashe K
 */
@RestController
@PermissionGroup(code = "CORE_ROLES_AND_ACCESS", name = "Roles and access")
@RequestMapping("/api/core/authorization")
public class AuthorizationPermissionController {

  private final CorePermissionSource permissionSource;
  private final PermissionManifestCollector manifestCollector;

  public AuthorizationPermissionController(
      CorePermissionSource permissionSource, PermissionManifestCollector manifestCollector) {
    this.permissionSource = permissionSource;
    this.manifestCollector = manifestCollector;
  }

  @PreAuthorize("isAuthenticated()")
  @GetMapping("/role-permission-map")
  @PublicEndpoint("Services expand token roles with it; it lists role and permission codes only.")
  public RolePermissionMap rolePermissionMap(JwtAuthenticationToken authentication) {
    Map<String, Set<String>> roles = permissionSource.rolePermissionMapAcrossScopes();
    return new RolePermissionMap(Integer.toHexString(roles.hashCode()), roles);
  }

  @PreAuthorize("isAuthenticated()")
  @GetMapping("/effective-permissions")
  @PublicEndpoint("Every signed-in user may read their own permissions.")
  public EffectivePermissions effectivePermissions(JwtAuthenticationToken authentication) {
    return new EffectivePermissions(
        permissionSource.userPermissionsAcrossScopes(authentication.getToken()));
  }

  /**
   * Collects every running service's permission manifest now, instead of waiting for the schedule.
   */
  @PostMapping("/capability-manifests/collect")
  @RequiresPermission(
      value = "CORE_AUTHORIZATION_SYNC",
      name = "Synchronize the permission catalogue",
      description = "Collect permission manifests from running services into the catalogue.",
      risk = PermissionRisk.CRITICAL)
  public List<CollectionResult> collectManifests() {
    return manifestCollector.collectAll();
  }

  public record RolePermissionMap(String version, Map<String, Set<String>> roles) {}

  public record EffectivePermissions(Set<String> permissionCodes) {}
}
