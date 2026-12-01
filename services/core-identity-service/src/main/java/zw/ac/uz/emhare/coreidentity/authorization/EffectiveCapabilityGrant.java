package zw.ac.uz.emhare.coreidentity.authorization;

import java.util.UUID;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationScopeType;

/** One effective capability resolved through a specific assignment and scope. @author Tinashe K */
public record EffectiveCapabilityGrant(
    UUID assignmentId,
    String roleCode,
    String capabilityCode,
    AuthorizationScopeType scopeType,
    UUID scopeId) {

  public boolean allows(
      String requestedCapability,
      AuthorizationScopeType requestedScopeType,
      UUID requestedScopeId) {
    if (!capabilityCode.equals(requestedCapability) || scopeType != requestedScopeType) {
      return false;
    }
    return switch (scopeType) {
      case INSTITUTION -> true;
      case ACADEMIC_UNIT -> scopeId != null && scopeId.equals(requestedScopeId);
      case SELF -> requestedScopeId == null || scopeId == null || scopeId.equals(requestedScopeId);
    };
  }
}
