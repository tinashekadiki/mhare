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
    EffectiveAccessSummary authorizationAccess,
    boolean portalApprovalPending) {

  @com.fasterxml.jackson.annotation.JsonProperty("portalAccess")
  public String portalAccess() {
    if (!"ACTIVE".equals(user.status())) return "NONE";
    if (operationalAccess) return "ADMIN";
    var codes = roleAssignments.stream().map(UserRoleAssignmentSummary::roleCode).toList();
    if (!Set.of("APPLICANT", "STUDENT").containsAll(codes)) return "NONE";
    if (codes.contains("STUDENT")) return "STUDENT";
    return codes.contains("APPLICANT") ? "APPLICANT" : "NONE";
  }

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
        null,
        false);
  }
}
