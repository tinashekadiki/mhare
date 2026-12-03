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

  /**
   * One assignable permission, the scope types it may be bound to, and the controller groups that
   * use it.
   */
  public record Permission(
      String code,
      String name,
      String description,
      String riskLevel,
      Set<String> allowedScopeTypes,
      List<Group> groups) {

    public Permission {
      groups = groups == null ? List.of() : List.copyOf(groups);
    }

    public Permission(
        String code,
        String name,
        String description,
        String riskLevel,
        Set<String> allowedScopeTypes) {
      this(code, name, description, riskLevel, allowedScopeTypes, List.of());
    }
  }

  /** A controller group from {@link PermissionGroup}. */
  public record Group(String code, String name) {}

  public Set<String> codes() {
    return capabilities.stream()
        .map(Permission::code)
        .collect(java.util.stream.Collectors.toCollection(java.util.LinkedHashSet::new));
  }
}
