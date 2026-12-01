package zw.ac.uz.emhare.coreidentity.rbac;

import java.util.List;
import java.util.Set;
import zw.ac.uz.emhare.coreidentity.authorization.EffectiveAccessSummary;

public record CurrentUserProfile(
    CoreUserSummary user,
    List<UserRoleAssignmentSummary> roleAssignments,
    Set<String> realmRoles,
    Set<String> effectivePermissionCodes,
    boolean operationalAccess,
    String institutionBrandingJson,
    EffectiveAccessSummary authorizationAccess) {

  public CurrentUserProfile(
      CoreUserSummary user,
      List<UserRoleAssignmentSummary> roleAssignments,
      Set<String> realmRoles,
      Set<String> effectivePermissionCodes,
      boolean operationalAccess,
      String institutionBrandingJson) {
    this(
        user,
        roleAssignments,
        realmRoles,
        effectivePermissionCodes,
        operationalAccess,
        institutionBrandingJson,
        null);
  }
}
