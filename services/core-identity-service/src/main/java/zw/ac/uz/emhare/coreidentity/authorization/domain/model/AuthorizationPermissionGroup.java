package zw.ac.uz.emhare.coreidentity.authorization.domain.model;

/**
 * A controller group a capability is assigned from (ADR-0023), for example {@code
 * FINANCE_FEE_STRUCTURES} "Fee structures".
 *
 * @author Tinashe K
 */
public record AuthorizationPermissionGroup(String code, String name) {

  public AuthorizationPermissionGroup {
    if (code == null || code.isBlank()) {
      throw new IllegalArgumentException("Permission group code is required.");
    }
    if (name == null || name.isBlank()) {
      throw new IllegalArgumentException("Permission group name is required.");
    }
    code = code.trim();
    name = name.trim();
  }
}
