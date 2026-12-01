package zw.ac.uz.emhare.common.security.permission;

import java.util.List;
import java.util.Set;

/**
 * The permissions a service enforces, in the shape Core's capability catalogue accepts.
 *
 * <p>{@code complete} is true only once every controller method in the service declares its
 * permission. Core registers only complete manifests, because registering a partial one would
 * retire the service's existing capabilities that are not yet annotated.
 *
 * @author Tinashe K
 */
public record PermissionManifest(
    String serviceCode, String manifestVersion, boolean complete, List<Permission> capabilities) {

  /** One assignable permission and the scope types it may be bound to. */
  public record Permission(
      String code,
      String name,
      String description,
      String riskLevel,
      Set<String> allowedScopeTypes) {}

  public Set<String> codes() {
    return capabilities.stream()
        .map(Permission::code)
        .collect(java.util.stream.Collectors.toCollection(java.util.LinkedHashSet::new));
  }
}
