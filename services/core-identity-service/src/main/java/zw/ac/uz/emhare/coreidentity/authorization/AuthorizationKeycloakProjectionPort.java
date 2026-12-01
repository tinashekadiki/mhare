package zw.ac.uz.emhare.coreidentity.authorization;

import java.util.UUID;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationPrincipalType;

/** Downstream Keycloak projection; never used to decide application access. @author Tinashe K */
public interface AuthorizationKeycloakProjectionPort {
  /** ADR-0023: creates or updates the client role that represents one permission. */
  void upsertPermissionRole(String permissionCode, String name, String description);

  /**
   * ADR-0023: makes an eMhare role a composite of exactly these permission roles. The web token is
   * scope-mapped to eMhare roles only, so permissions never expand into the token.
   */
  void setRolePermissions(String roleCode, java.util.Set<String> permissionCodes);

  void upsertClientRole(String roleCode, String roleName, String description);

  void assignClientRole(
      AuthorizationPrincipalType principalType,
      String principalReference,
      UUID keycloakUserId,
      String roleCode);

  void removeClientRole(
      AuthorizationPrincipalType principalType,
      String principalReference,
      UUID keycloakUserId,
      String roleCode);

  boolean hasClientRole(
      AuthorizationPrincipalType principalType,
      String principalReference,
      UUID keycloakUserId,
      String roleCode);
}
