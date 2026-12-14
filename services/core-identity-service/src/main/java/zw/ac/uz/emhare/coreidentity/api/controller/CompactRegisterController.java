package zw.ac.uz.emhare.coreidentity.api.controller;

import static zw.ac.uz.emhare.common.persistence.CompactRecord.field;

import jakarta.persistence.EntityManager;
import java.util.Map;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import zw.ac.uz.emhare.common.persistence.CompactRecord;
import zw.ac.uz.emhare.common.security.permission.DeclaresPermissions;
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

/** Details and recorded revisions for the service's administrative registers. @author Tinashe K */
@RestController
@Transactional(readOnly = true)
@RequestMapping("/api/core/compact-records")
public class CompactRegisterController {
  private static final Map<String, CompactRecord> RECORDS =
      Map.ofEntries(
          Map.entry(
              "platform-users",
              CompactRecord.of(
                  PlatformUser.class,
                  "User",
                  field("Display name", PlatformUser::getDisplayName),
                  field("Username", PlatformUser::getUsername),
                  field("First name", PlatformUser::getFirstName),
                  field("Last name", PlatformUser::getLastName),
                  field("Status", PlatformUser::getStatus),
                  field("Middle names", PlatformUser::getMiddleNames),
                  field("Last login at", PlatformUser::getLastLoginAt))),
          Map.entry(
              "roles",
              CompactRecord.of(
                  Role.class,
                  "Role",
                  field("Name", Role::getName),
                  field("Code", Role::getCode),
                  field("Scope", Role::getScope),
                  field("System managed", Role::isSystemManaged))),
          Map.entry(
              "role-permissions",
              CompactRecord.of(
                  RolePermission.class,
                  "Role permission grant",
                  field("Permission", (RolePermission grant) -> grant.getPermission().getCode()),
                  field("Role", grant -> grant.getRole().getCode()))),
          Map.entry(
              "permissions",
              CompactRecord.of(
                  Permission.class,
                  "Permission",
                  field("Name", Permission::getName),
                  field("Code", Permission::getCode),
                  field("Description", Permission::getDescription),
                  field("Category", Permission::getCategory))),
          Map.entry(
              "user-role-assignments",
              CompactRecord.of(
                  UserRoleAssignment.class,
                  "User role assignment",
                  field("Starts at", UserRoleAssignment::getStartsAt),
                  field("Ends at", UserRoleAssignment::getEndsAt))),
          Map.entry(
              "lookup-sets",
              CompactRecord.of(
                  LookupSet.class,
                  "Lookup set",
                  field("Name", LookupSet::getName),
                  field("Code", LookupSet::getCode),
                  field("Description", LookupSet::getDescription))),
          Map.entry(
              "lookup-values",
              CompactRecord.of(
                  LookupValue.class,
                  "Lookup value",
                  field("Name", LookupValue::getName),
                  field("Code", LookupValue::getCode),
                  field("Lookup set ID", row -> row.getLookupSet().getId()),
                  field("Sort order", LookupValue::getSortOrder),
                  field("Active", LookupValue::isActive))),
          Map.entry(
              "countries",
              CompactRecord.of(
                  Country.class,
                  "Country",
                  field("Name", Country::getName),
                  field("Iso2 code", Country::getIso2Code),
                  field("Iso3 code", Country::getIso3Code),
                  field("Nationality name", Country::getNationalityName))),
          Map.entry(
              "audit-events",
              CompactRecord.of(
                  AuditEvent.class,
                  "Audit event",
                  field("Event type", AuditEvent::getEventType),
                  field("Subject type", AuditEvent::getSubjectType),
                  field("Occurred at", AuditEvent::getOccurredAt))),
          Map.entry(
              "login-events",
              CompactRecord.of(
                  LoginEvent.class,
                  "Login event",
                  field("Username", LoginEvent::getUsername),
                  field("Occurred at", LoginEvent::getOccurredAt),
                  field("Outcome", LoginEvent::getOutcome))),
          Map.entry(
              "workflow-tasks",
              CompactRecord.of(
                  WorkflowTask.class,
                  "Workflow task",
                  field("Title", WorkflowTask::getTitle),
                  field("Status", WorkflowTask::getStatus),
                  field("Description", WorkflowTask::getDescription),
                  field("Task reference", WorkflowTask::getTaskReference),
                  field("Assignee type", WorkflowTask::getAssigneeType),
                  field("Scope type", WorkflowTask::getScopeType),
                  field("Due at", WorkflowTask::getDueAt),
                  field("Claimed at", WorkflowTask::getClaimedAt),
                  field("Completed at", WorkflowTask::getCompletedAt))),
          Map.entry(
              "workflow-instances",
              CompactRecord.of(
                  WorkflowInstance.class,
                  "Workflow instance",
                  field("Title", WorkflowInstance::getTitle),
                  field("Status", WorkflowInstance::getStatus),
                  field("Workflow code", WorkflowInstance::getWorkflowCode),
                  field("Subject type", WorkflowInstance::getSubjectType),
                  field("Subject reference", WorkflowInstance::getSubjectReference),
                  field("Initiated at", WorkflowInstance::getInitiatedAt),
                  field("Completed at", WorkflowInstance::getCompletedAt))),
          Map.entry(
              "workflow-decisions",
              CompactRecord.of(
                  WorkflowDecision.class,
                  "Workflow decision",
                  field("Decision code", WorkflowDecision::getDecisionCode),
                  field("Decided at", WorkflowDecision::getDecidedAt))),
          Map.entry(
              "authorization-roles",
              CompactRecord.of(
                  AuthorizationRoleBundle.class,
                  "Governed role",
                  field("Name", AuthorizationRoleBundle::getName),
                  field("Code", AuthorizationRoleBundle::getCode),
                  field("Status", AuthorizationRoleBundle::getStatus),
                  field("Description", AuthorizationRoleBundle::getDescription),
                  field("System managed", AuthorizationRoleBundle::isSystemManaged))),
          Map.entry(
              "authorization-role-versions",
              CompactRecord.of(
                  AuthorizationRoleVersion.class,
                  "Governed role version",
                  field("Status", AuthorizationRoleVersion::getStatus),
                  field("Version number", AuthorizationRoleVersion::getVersionNumber),
                  field("Submitted at", AuthorizationRoleVersion::getSubmittedAt),
                  field("Approved at", AuthorizationRoleVersion::getApprovedAt),
                  field("Published at", AuthorizationRoleVersion::getPublishedAt))),
          Map.entry(
              "authorization-assignments",
              CompactRecord.of(
                  AuthorizationAssignment.class,
                  "Authorization assignment",
                  field("Status", AuthorizationAssignment::getStatus),
                  field("Principal type", AuthorizationAssignment::getPrincipalType),
                  field("Principal reference", AuthorizationAssignment::getPrincipalReference),
                  field("Version policy", AuthorizationAssignment::getVersionPolicy),
                  field("Starts at", AuthorizationAssignment::getStartsAt),
                  field("Ends at", AuthorizationAssignment::getEndsAt))),
          Map.entry(
              "authorization-approvals",
              CompactRecord.of(
                  AuthorizationApprovalRequest.class,
                  "Access approval request",
                  field("Status", AuthorizationApprovalRequest::getStatus),
                  field("Target type", AuthorizationApprovalRequest::getTargetType),
                  field("Action code", AuthorizationApprovalRequest::getActionCode),
                  field("Requested at", AuthorizationApprovalRequest::getRequestedAt))),
          Map.entry(
              "authorization-capabilities",
              CompactRecord.of(
                  AuthorizationCapability.class,
                  "Capability",
                  field("Name", AuthorizationCapability::getName),
                  field("Code", AuthorizationCapability::getCode),
                  field("Description", AuthorizationCapability::getDescription),
                  field("Service code", AuthorizationCapability::getServiceCode),
                  field("Risk level", AuthorizationCapability::getRiskLevel),
                  field("Manifest version", AuthorizationCapability::getManifestVersion),
                  field("Assignable", AuthorizationCapability::isAssignable),
                  field("Registered at", AuthorizationCapability::getRegisteredAt))),
          Map.entry(
              "authorization-sync-events",
              CompactRecord.of(
                  AuthorizationKeycloakSyncEvent.class,
                  "Keycloak synchronization event",
                  field("Status", AuthorizationKeycloakSyncEvent::getStatus),
                  field("Aggregate type", AuthorizationKeycloakSyncEvent::getAggregateType),
                  field("Action code", AuthorizationKeycloakSyncEvent::getActionCode),
                  field("Attempt count", AuthorizationKeycloakSyncEvent::getAttemptCount),
                  field("Next attempt at", AuthorizationKeycloakSyncEvent::getNextAttemptAt),
                  field("Processed at", AuthorizationKeycloakSyncEvent::getProcessedAt))));

  private final EntityManager entityManager;

  public CompactRegisterController(EntityManager entityManager) {
    this.entityManager = entityManager;
  }

  @PreAuthorize("hasAnyAuthority('PERM_CORE_USER_MANAGE')")
  @DeclaresPermissions(
      existingOnly = true,
      value = {"CORE_USER_MANAGE"})
  @GetMapping("/{kind:platform-users}/{id}")
  public CompactRecord.Result readPlatformUsers(
      @PathVariable String kind,
      @PathVariable UUID id,
      @RequestParam(defaultValue = "false") boolean audit) {
    return RECORDS.get(kind).read(entityManager, id, audit);
  }

  @PreAuthorize("hasAnyAuthority('PERM_CORE_ROLE_MANAGE', 'PERM_CORE_ROLE_ASSIGN')")
  @DeclaresPermissions(
      existingOnly = true,
      value = {"CORE_ROLE_MANAGE", "CORE_ROLE_ASSIGN"})
  @GetMapping("/{kind:roles|role-permissions}/{id}")
  public CompactRecord.Result readRoles(
      @PathVariable String kind,
      @PathVariable UUID id,
      @RequestParam(defaultValue = "false") boolean audit) {
    return RECORDS.get(kind).read(entityManager, id, audit);
  }

  @PreAuthorize("hasAnyAuthority('PERM_CORE_PERMISSION_MANAGE')")
  @DeclaresPermissions(
      existingOnly = true,
      value = {"CORE_PERMISSION_MANAGE"})
  @GetMapping("/{kind:permissions}/{id}")
  public CompactRecord.Result readPermissions(
      @PathVariable String kind,
      @PathVariable UUID id,
      @RequestParam(defaultValue = "false") boolean audit) {
    return RECORDS.get(kind).read(entityManager, id, audit);
  }

  @PreAuthorize("hasAnyAuthority('PERM_CORE_ROLE_ASSIGN')")
  @DeclaresPermissions(
      existingOnly = true,
      value = {"CORE_ROLE_ASSIGN"})
  @GetMapping("/{kind:user-role-assignments}/{id}")
  public CompactRecord.Result readUserRoleAssignments(
      @PathVariable String kind,
      @PathVariable UUID id,
      @RequestParam(defaultValue = "false") boolean audit) {
    return RECORDS.get(kind).read(entityManager, id, audit);
  }

  @PreAuthorize("hasAnyAuthority('PERM_CORE_REFERENCE_MANAGE')")
  @DeclaresPermissions(
      existingOnly = true,
      value = {"CORE_REFERENCE_MANAGE"})
  @GetMapping("/{kind:lookup-sets|lookup-values|countries}/{id}")
  public CompactRecord.Result readLookupSets(
      @PathVariable String kind,
      @PathVariable UUID id,
      @RequestParam(defaultValue = "false") boolean audit,
      @RequestParam(defaultValue = "false") boolean includeDeleted) {
    return RECORDS.get(kind).read(entityManager, id, audit, includeDeleted);
  }

  @PreAuthorize("hasAnyAuthority('PERM_CORE_AUDIT_READ')")
  @DeclaresPermissions(
      existingOnly = true,
      value = {"CORE_AUDIT_READ"})
  @GetMapping("/{kind:audit-events|login-events}/{id}")
  public CompactRecord.Result readAuditEvents(
      @PathVariable String kind,
      @PathVariable UUID id,
      @RequestParam(defaultValue = "false") boolean audit) {
    return RECORDS.get(kind).read(entityManager, id, audit);
  }

  @PreAuthorize("hasAnyAuthority('PERM_CORE_WORKFLOW_MANAGE')")
  @DeclaresPermissions(
      existingOnly = true,
      value = {"CORE_WORKFLOW_MANAGE"})
  @GetMapping("/{kind:workflow-tasks|workflow-instances|workflow-decisions}/{id}")
  public CompactRecord.Result readWorkflowTasks(
      @PathVariable String kind,
      @PathVariable UUID id,
      @RequestParam(defaultValue = "false") boolean audit) {
    return RECORDS.get(kind).read(entityManager, id, audit);
  }

  @PreAuthorize(
      "hasAnyAuthority('PERM_CORE_AUTHORIZATION_ROLE_MANAGE', 'PERM_CORE_AUTHORIZATION_ASSIGN')")
  @DeclaresPermissions(
      existingOnly = true,
      value = {"CORE_AUTHORIZATION_ROLE_MANAGE", "CORE_AUTHORIZATION_ASSIGN"})
  @GetMapping("/{kind:authorization-roles|authorization-role-versions}/{id}")
  public CompactRecord.Result readAuthorizationRoles(
      @PathVariable String kind,
      @PathVariable UUID id,
      @RequestParam(defaultValue = "false") boolean audit) {
    return RECORDS.get(kind).read(entityManager, id, audit);
  }

  @PreAuthorize("hasAnyAuthority('PERM_CORE_AUTHORIZATION_ASSIGN')")
  @DeclaresPermissions(
      existingOnly = true,
      value = {"CORE_AUTHORIZATION_ASSIGN"})
  @GetMapping("/{kind:authorization-assignments}/{id}")
  public CompactRecord.Result readAuthorizationAssignments(
      @PathVariable String kind,
      @PathVariable UUID id,
      @RequestParam(defaultValue = "false") boolean audit) {
    return RECORDS.get(kind).read(entityManager, id, audit);
  }

  @PreAuthorize("hasAnyAuthority('PERM_CORE_AUTHORIZATION_APPROVE')")
  @DeclaresPermissions(
      existingOnly = true,
      value = {"CORE_AUTHORIZATION_APPROVE"})
  @GetMapping("/{kind:authorization-approvals}/{id}")
  public CompactRecord.Result readAuthorizationApprovals(
      @PathVariable String kind,
      @PathVariable UUID id,
      @RequestParam(defaultValue = "false") boolean audit) {
    return RECORDS.get(kind).read(entityManager, id, audit);
  }

  @PreAuthorize(
      "hasAnyAuthority('PERM_CORE_AUTHORIZATION_ROLE_MANAGE', 'PERM_CORE_AUTHORIZATION_ASSIGN',"
          + " 'PERM_CORE_AUTHORIZATION_SYNC')")
  @DeclaresPermissions(
      existingOnly = true,
      value = {
        "CORE_AUTHORIZATION_ROLE_MANAGE",
        "CORE_AUTHORIZATION_ASSIGN",
        "CORE_AUTHORIZATION_SYNC"
      })
  @GetMapping("/{kind:authorization-capabilities}/{id}")
  public CompactRecord.Result readAuthorizationCapabilities(
      @PathVariable String kind,
      @PathVariable UUID id,
      @RequestParam(defaultValue = "false") boolean audit) {
    return RECORDS.get(kind).read(entityManager, id, audit);
  }

  @PreAuthorize("hasAnyAuthority('PERM_CORE_AUTHORIZATION_SYNC')")
  @DeclaresPermissions(
      existingOnly = true,
      value = {"CORE_AUTHORIZATION_SYNC"})
  @GetMapping("/{kind:authorization-sync-events}/{id}")
  public CompactRecord.Result readAuthorizationSyncEvents(
      @PathVariable String kind,
      @PathVariable UUID id,
      @RequestParam(defaultValue = "false") boolean audit) {
    return RECORDS.get(kind).read(entityManager, id, audit);
  }
}
