package zw.ac.uz.emhare.coreidentity.rbac;

import java.util.UUID;

/**
 * @author Tinashe K
 */
public interface IdentityProvisioningPort {

  ProvisionedIdentity provisionUser(String username, String email, String displayName);

  void synchronizeStudentUsername(UUID keycloakUserId, String registrationNumber);

  void deleteUser(UUID keycloakUserId);

  void updateOfficialName(
      UUID keycloakUserId, String firstName, String middleNames, String lastName);

  /**
   * Makes the user's realm roles within {@code managedRealmRoles} equal to {@code
   * grantedRealmRoles}. Realm roles outside the managed set (for example Keycloak defaults) are
   * left untouched.
   */
  void synchronizeRealmRoles(
      UUID keycloakUserId,
      java.util.Set<String> grantedRealmRoles,
      java.util.Set<String> managedRealmRoles);

  record ProvisionedIdentity(UUID keycloakUserId, boolean created, String temporaryPassword) {}
}
