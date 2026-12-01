package zw.ac.uz.emhare.coreidentity.authorization;

import java.util.UUID;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationPrincipalType;

/** Downstream Keycloak projection; never used to decide application access. @author Tinashe K */
public interface AuthorizationKeycloakProjectionPort {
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
