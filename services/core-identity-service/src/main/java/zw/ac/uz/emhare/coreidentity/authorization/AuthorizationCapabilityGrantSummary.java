package zw.ac.uz.emhare.coreidentity.authorization;

import java.util.UUID;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationRoleVersionGrant;

/**
 * @author Tinashe K
 */
public record AuthorizationCapabilityGrantSummary(
    UUID id,
    UUID capabilityId,
    String capabilityCode,
    String capabilityName,
    String serviceCode,
    UUID scopeSlotId,
    String scopeSlotKey) {
  static AuthorizationCapabilityGrantSummary from(AuthorizationRoleVersionGrant grant) {
    return new AuthorizationCapabilityGrantSummary(
        grant.getId(),
        grant.getCapability().getId(),
        grant.getCapability().getCode(),
        grant.getCapability().getName(),
        grant.getCapability().getServiceCode(),
        grant.getScopeSlot().getId(),
        grant.getScopeSlot().getSlotKey());
  }
}
