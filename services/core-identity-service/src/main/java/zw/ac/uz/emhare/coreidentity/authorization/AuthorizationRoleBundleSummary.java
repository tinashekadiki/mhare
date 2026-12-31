package zw.ac.uz.emhare.coreidentity.authorization;

import java.util.List;
import java.util.UUID;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationRoleBundle;

/**
 * @author Tinashe K
 */
public record AuthorizationRoleBundleSummary(
    UUID id,
    String code,
    String name,
    String description,
    String status,
    boolean systemManaged,
    UUID currentPublishedVersionId,
    List<AuthorizationRoleVersionSummary> versions,
    Long permissionCount,
    Long userCount) {
  static AuthorizationRoleBundleSummary from(
      AuthorizationRoleBundle bundle, List<AuthorizationRoleVersionSummary> versions) {
    return from(bundle, versions, null, null);
  }

  static AuthorizationRoleBundleSummary from(
      AuthorizationRoleBundle bundle,
      List<AuthorizationRoleVersionSummary> versions,
      Long permissionCount,
      Long userCount) {
    return new AuthorizationRoleBundleSummary(
        bundle.getId(),
        bundle.getCode(),
        bundle.getName(),
        bundle.getDescription(),
        bundle.getStatus().name(),
        bundle.isSystemManaged(),
        bundle.getCurrentPublishedVersionId(),
        List.copyOf(versions),
        permissionCount,
        userCount);
  }
}
