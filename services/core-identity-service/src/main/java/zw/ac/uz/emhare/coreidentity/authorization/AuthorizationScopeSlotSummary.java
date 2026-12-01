package zw.ac.uz.emhare.coreidentity.authorization;

import java.util.UUID;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationRoleScopeSlot;

/**
 * @author Tinashe K
 */
public record AuthorizationScopeSlotSummary(
    UUID id, String slotKey, String scopeType, boolean required, String description) {
  static AuthorizationScopeSlotSummary from(AuthorizationRoleScopeSlot slot) {
    return new AuthorizationScopeSlotSummary(
        slot.getId(),
        slot.getSlotKey(),
        slot.getScopeType().name(),
        slot.isRequired(),
        slot.getDescription());
  }
}
