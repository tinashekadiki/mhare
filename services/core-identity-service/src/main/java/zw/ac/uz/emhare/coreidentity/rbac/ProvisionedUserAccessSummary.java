package zw.ac.uz.emhare.coreidentity.rbac;

import java.util.List;
import zw.ac.uz.emhare.coreidentity.authorization.AuthorizationAssignmentSummary;

/**
 * @author Tinashe K
 */
public record ProvisionedUserAccessSummary(
    CoreUserSummary user,
    List<AuthorizationAssignmentSummary> roleAssignments,
    boolean keycloakIdentityCreated,
    String temporaryPassword) {}
