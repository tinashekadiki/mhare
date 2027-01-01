package zw.ac.uz.emhare.coreidentity.api.controller;

import java.util.Map;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import zw.ac.uz.emhare.common.security.permission.*;
import zw.ac.uz.emhare.coreidentity.CoreRegisterPage;
import zw.ac.uz.emhare.coreidentity.authorization.*;
import zw.ac.uz.emhare.coreidentity.authorization.AuthorizationRegister.Option;
import zw.ac.uz.emhare.coreidentity.authorization.AuthorizationRegister.Queue;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationPrincipalType;

/**
 * @author Tinashe K
 */
@RestController
@PermissionGroup(code = "CORE_ROLES_AND_ACCESS", name = "Roles and access")
@RequestMapping("/api/core")
public class AuthorizationRegisterController {
  private final AuthorizationRegister register;

  private final DirectAssignments direct;

  public AuthorizationRegisterController(AuthorizationRegister register, DirectAssignments direct) {
    this.direct = direct;
    this.register = register;
  }

  @PreAuthorize(
      "hasAuthority('PERM_CORE_USER_MANAGE') and hasAuthority('PERM_CORE_AUTHORIZATION_ASSIGN')")
  @DeclaresPermissions({"CORE_USER_MANAGE", "CORE_AUTHORIZATION_ASSIGN"})
  @GetMapping("/registers/directAssignments")
  public CoreRegisterPage<DirectAssignments.Row> directAssignments(
      @RequestParam("userId") UUID userId, @RequestParam Map<String, String> params) {
    return direct.page(userId, params);
  }

  private static final String ROLE_ACCESS =
      "hasAuthority('PERM_CORE_AUTHORIZATION_ROLE_MANAGE') or"
          + " hasAuthority('PERM_CORE_AUTHORIZATION_ASSIGN')";
  private static final String CATALOGUE_ACCESS =
      ROLE_ACCESS + " or hasAuthority('PERM_CORE_AUTHORIZATION_SYNC')";

  @PreAuthorize(ROLE_ACCESS)
  @DeclaresPermissions({"CORE_AUTHORIZATION_ROLE_MANAGE", "CORE_AUTHORIZATION_ASSIGN"})
  @GetMapping("/registers/governedRoles")
  public CoreRegisterPage<AuthorizationRoleBundleSummary> roles(
      @RequestParam Map<String, String> params) {
    return register.roles(params);
  }

  @PreAuthorize(ROLE_ACCESS)
  @DeclaresPermissions({"CORE_AUTHORIZATION_ROLE_MANAGE", "CORE_AUTHORIZATION_ASSIGN"})
  @GetMapping("/lookups/governedRoles")
  public CoreRegisterPage<Option> roleOptions(@RequestParam Map<String, String> params) {
    return register.roleOptions(params);
  }

  @PreAuthorize(ROLE_ACCESS)
  @DeclaresPermissions({"CORE_AUTHORIZATION_ROLE_MANAGE", "CORE_AUTHORIZATION_ASSIGN"})
  @GetMapping("/lookups/governedRoleVersions")
  public CoreRegisterPage<Option> versionOptions(
      @RequestParam java.util.UUID roleId, @RequestParam Map<String, String> params) {
    return register.versionOptions(roleId, params);
  }

  @PreAuthorize(ROLE_ACCESS)
  @DeclaresPermissions({"CORE_AUTHORIZATION_ROLE_MANAGE", "CORE_AUTHORIZATION_ASSIGN"})
  @GetMapping("/registers/governedRoleVersions")
  public CoreRegisterPage<AuthorizationRoleVersionSummary> versions(
      @RequestParam java.util.UUID roleId, @RequestParam Map<String, String> params) {
    return register.versions(roleId, params);
  }

  @PreAuthorize(CATALOGUE_ACCESS)
  @DeclaresPermissions({
    "CORE_AUTHORIZATION_ROLE_MANAGE",
    "CORE_AUTHORIZATION_ASSIGN",
    "CORE_AUTHORIZATION_SYNC"
  })
  @GetMapping("/registers/authorisationCapabilities")
  public Queue<AuthorizationCapabilitySummary> capabilities(
      @RequestParam Map<String, String> params) {
    return register.capabilities(params);
  }

  @PreAuthorize(CATALOGUE_ACCESS)
  @DeclaresPermissions({
    "CORE_AUTHORIZATION_ROLE_MANAGE",
    "CORE_AUTHORIZATION_ASSIGN",
    "CORE_AUTHORIZATION_SYNC"
  })
  @GetMapping("/lookups/authorisationCapabilities")
  public CoreRegisterPage<Option> capabilityOptions(@RequestParam Map<String, String> params) {
    return register.capabilityOptions(params);
  }

  @PreAuthorize(CATALOGUE_ACCESS)
  @DeclaresPermissions({
    "CORE_AUTHORIZATION_ROLE_MANAGE",
    "CORE_AUTHORIZATION_ASSIGN",
    "CORE_AUTHORIZATION_SYNC"
  })
  @GetMapping("/lookups/permissionServices")
  public CoreRegisterPage<Option> services(@RequestParam Map<String, String> params) {
    return register.groupOptions(params, false);
  }

  @PreAuthorize(CATALOGUE_ACCESS)
  @DeclaresPermissions({
    "CORE_AUTHORIZATION_ROLE_MANAGE",
    "CORE_AUTHORIZATION_ASSIGN",
    "CORE_AUTHORIZATION_SYNC"
  })
  @GetMapping("/lookups/permissionGroups")
  public CoreRegisterPage<Option> groups(@RequestParam Map<String, String> params) {
    return register.groupOptions(params, true);
  }

  @RequiresPermission(
      value = "CORE_AUTHORIZATION_ASSIGN",
      name = "Assign governed roles",
      risk = PermissionRisk.CRITICAL)
  @GetMapping("/registers/governedAssignments")
  public CoreRegisterPage<AuthorizationAssignmentSummary> assignments(
      @RequestParam AuthorizationPrincipalType principalType,
      @RequestParam String principalReference,
      @RequestParam Map<String, String> params) {
    return register.assignments(principalType, principalReference, params);
  }

  @RequiresPermission(
      value = "CORE_AUTHORIZATION_APPROVE",
      name = "Approve authorization changes",
      risk = PermissionRisk.CRITICAL)
  @GetMapping("/registers/authorisationApprovals")
  public CoreRegisterPage<AuthorizationApprovalSummary> approvals(
      @RequestParam Map<String, String> params) {
    return register.approvals(params);
  }

  @RequiresPermission(
      value = "CORE_AUTHORIZATION_SYNC",
      name = "Manage authorization synchronization",
      risk = PermissionRisk.CRITICAL)
  @GetMapping("/registers/keycloakSync")
  public Queue<AuthorizationSyncSummary> sync(@RequestParam Map<String, String> params) {
    return register.sync(params);
  }
}
