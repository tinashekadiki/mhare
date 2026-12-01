package zw.ac.uz.emhare.coreidentity.authorization;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationCapability;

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
        capability.getManifestVersion(),
        capability.isAssignable(),
        capability.getRegisteredAt());
  }
}
