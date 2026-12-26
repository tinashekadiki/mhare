package zw.ac.uz.emhare.coreidentity.api.controller;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import zw.ac.uz.emhare.common.security.permission.*;
import zw.ac.uz.emhare.coreidentity.CoreRegisterPage;
import zw.ac.uz.emhare.coreidentity.rbac.*;
import zw.ac.uz.emhare.coreidentity.rbac.domain.model.PermissionCategory;

/**
 * @author Tinashe K
 */
@RestController
@RequestMapping("/api/core")
@PermissionGroup(code = "CORE_ADMINISTRATION", name = "Core administration")
public class CoreAccessRegisterController {
  private final CoreAccessRegister register;

  public CoreAccessRegisterController(CoreAccessRegister register) {
    this.register = register;
  }

  private static final String ROLE_ACCESS =
      "hasAuthority('PERM_CORE_ROLE_MANAGE') or hasAuthority('PERM_CORE_ROLE_ASSIGN')";

  @PreAuthorize(ROLE_ACCESS)
  @DeclaresPermissions({"CORE_ROLE_MANAGE", "CORE_ROLE_ASSIGN"})
  @GetMapping({"/registers/roles", "/lookups/roles"})
  public CoreRegisterPage<RoleSummary> roles(@RequestParam Map<String, String> params) {
    return register.roles(params);
  }

  @PreAuthorize(ROLE_ACCESS)
  @DeclaresPermissions({"CORE_ROLE_MANAGE", "CORE_ROLE_ASSIGN"})
  @GetMapping("/registers/roleGrants")
  public CoreRegisterPage<RolePermissionSummary> grants(@RequestParam Map<String, String> params) {
    return register.grants(params);
  }

  @PreAuthorize(ROLE_ACCESS)
  @DeclaresPermissions({"CORE_ROLE_MANAGE", "CORE_ROLE_ASSIGN"})
  @GetMapping("/roles/{roleId}/access-areas")
  public List<PermissionCategory> accessAreas(@PathVariable("roleId") UUID roleId) {
    return register.accessAreas(roleId);
  }

  @RequiresPermission(
      value = "CORE_PERMISSION_MANAGE",
      name = "Manage permissions",
      risk = PermissionRisk.ELEVATED)
  @GetMapping({"/registers/permissions", "/lookups/permissions"})
  public CoreRegisterPage<PermissionSummary> permissions(@RequestParam Map<String, String> params) {
    return register.permissions(params);
  }

  @RequiresPermission(value = "CORE_ROLE_ASSIGN", name = "Assign roles")
  @GetMapping("/registers/userAssignments")
  public CoreRegisterPage<UserRoleAssignmentSummary> assignments(
      @RequestParam Map<String, String> params) {
    return register.assignments(params);
  }

  @PublicEndpoint(
      "Active applicant profile choices. Staff reference registers remain permission protected.")
  @GetMapping("/lookups/applicantProfile/{dataset}")
  public CoreRegisterPage<CoreAccessRegister.ApplicantOption> applicantOptions(
      @PathVariable("dataset") CoreAccessRegister.ApplicantDataset dataset,
      @RequestParam Map<String, String> params) {
    return register.applicantOptions(dataset, params);
  }

  @PublicEndpoint("Active country references for applicants and governed profile forms.")
  @GetMapping("/lookups/countries")
  public CoreRegisterPage<CoreAccessRegister.CountryOption> countryOptions(
      @RequestParam Map<String, String> params) {
    return register.countryOptions(params);
  }

  @RequiresPermission(
      value = "CORE_REFERENCE_MANAGE",
      name = "Manage reference data",
      risk = PermissionRisk.ELEVATED)
  @GetMapping("/registers/countries")
  public CoreRegisterPage<CountrySummary> countries(@RequestParam Map<String, String> params) {
    return register.countries(params);
  }

  @RequiresPermission(
      value = "CORE_REFERENCE_MANAGE",
      name = "Manage reference data",
      risk = PermissionRisk.ELEVATED)
  @GetMapping({"/registers/lookupSets", "/lookups/lookupSets"})
  public CoreRegisterPage<LookupSetSummary> lookupSets(@RequestParam Map<String, String> params) {
    return register.lookupSets(params);
  }

  @RequiresPermission(
      value = "CORE_REFERENCE_MANAGE",
      name = "Manage reference data",
      risk = PermissionRisk.ELEVATED)
  @GetMapping({"/registers/lookupValues", "/lookups/lookupValues"})
  public CoreRegisterPage<LookupValueSummary> lookupValues(
      @RequestParam Map<String, String> params) {
    return register.lookupValues(params);
  }
}
