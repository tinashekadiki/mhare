package zw.ac.uz.emhare.coreidentity.api.controller;

import static org.mockito.Mockito.mock;

import jakarta.persistence.EntityManager;
import java.util.Map;
import org.junit.jupiter.api.Test;
import zw.ac.uz.emhare.coreidentity.audit.domain.model.AuditEvent;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationApprovalRequest;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationAssignment;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationCapability;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationKeycloakSyncEvent;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationRoleBundle;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationRoleVersion;
import zw.ac.uz.emhare.coreidentity.rbac.domain.model.Country;
import zw.ac.uz.emhare.coreidentity.rbac.domain.model.LoginEvent;
import zw.ac.uz.emhare.coreidentity.rbac.domain.model.LookupSet;
import zw.ac.uz.emhare.coreidentity.rbac.domain.model.LookupValue;
import zw.ac.uz.emhare.coreidentity.rbac.domain.model.Permission;
import zw.ac.uz.emhare.coreidentity.rbac.domain.model.PlatformUser;
import zw.ac.uz.emhare.coreidentity.rbac.domain.model.Role;
import zw.ac.uz.emhare.coreidentity.rbac.domain.model.RolePermission;
import zw.ac.uz.emhare.coreidentity.rbac.domain.model.UserRoleAssignment;
import zw.ac.uz.emhare.coreidentity.workflow.domain.model.WorkflowDecision;
import zw.ac.uz.emhare.coreidentity.workflow.domain.model.WorkflowInstance;
import zw.ac.uz.emhare.coreidentity.workflow.domain.model.WorkflowTask;
import zw.ac.uz.emhare.testsupport.registers.CompactRegisterContract;

/**
 * @author Tinashe K
 */
class CompactRegisterContractTest {
  @Test
  void routesKnownRegisterRecordsToTheirServiceProjection() throws Exception {
    EntityManager manager = mock(EntityManager.class);
    CompactRegisterContract.verify(
        new CompactRegisterController(manager),
        manager,
        "/api/core/compact-records",
        Map.ofEntries(
            Map.entry("platform-users", PlatformUser.class),
            Map.entry("roles", Role.class),
            Map.entry("role-permissions", RolePermission.class),
            Map.entry("permissions", Permission.class),
            Map.entry("user-role-assignments", UserRoleAssignment.class),
            Map.entry("lookup-sets", LookupSet.class),
            Map.entry("lookup-values", LookupValue.class),
            Map.entry("countries", Country.class),
            Map.entry("audit-events", AuditEvent.class),
            Map.entry("login-events", LoginEvent.class),
            Map.entry("workflow-tasks", WorkflowTask.class),
            Map.entry("workflow-instances", WorkflowInstance.class),
            Map.entry("workflow-decisions", WorkflowDecision.class),
            Map.entry("authorization-roles", AuthorizationRoleBundle.class),
            Map.entry("authorization-role-versions", AuthorizationRoleVersion.class),
            Map.entry("authorization-assignments", AuthorizationAssignment.class),
            Map.entry("authorization-approvals", AuthorizationApprovalRequest.class),
            Map.entry("authorization-capabilities", AuthorizationCapability.class),
            Map.entry("authorization-sync-events", AuthorizationKeycloakSyncEvent.class)));
  }
}
