package zw.ac.uz.emhare.coreidentity.authorization;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationCapability;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationPermissionGroup;

/**
 * @author Tinashe K
 */
public record AuthorizationCapabilitySummary(
    UUID id,
    String code,
    String serviceCode,
    String name,
    String description,
    String riskLevel,
    Set<String> allowedScopeTypes,
    List<AuthorizationPermissionGroup> groups,
    String manifestVersion,
    boolean assignable,
    Instant registeredAt) {
  static AuthorizationCapabilitySummary from(AuthorizationCapability capability) {
    return new AuthorizationCapabilitySummary(
        capability.getId(),
        capability.getCode(),
        capability.getServiceCode(),
        capability.getName(),
        capability.getDescription(),
        capability.getRiskLevel().name(),
        capability.getAllowedScopeTypes(),
        capability.getPermissionGroups(),
        capability.getManifestVersion(),
        capability.isAssignable(),
        capability.getRegisteredAt());
  }
}
