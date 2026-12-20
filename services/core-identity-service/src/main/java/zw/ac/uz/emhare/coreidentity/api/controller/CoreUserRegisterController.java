package zw.ac.uz.emhare.coreidentity.api.controller;

import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import zw.ac.uz.emhare.common.security.permission.DeclaresPermissions;
import zw.ac.uz.emhare.common.security.permission.PermissionGroup;
import zw.ac.uz.emhare.common.security.permission.PermissionRisk;
import zw.ac.uz.emhare.common.security.permission.RequiresPermission;
import zw.ac.uz.emhare.coreidentity.CoreRegisterPage;
import zw.ac.uz.emhare.coreidentity.rbac.CoreUserRegister;
import zw.ac.uz.emhare.coreidentity.rbac.CoreUserRegister.UserChoice;
import zw.ac.uz.emhare.coreidentity.rbac.CoreUserSummary;

/**
 * @author Tinashe K
 */
@RestController
@RequestMapping("/api/core")
@PermissionGroup(code = "CORE_ADMINISTRATION", name = "Core administration")
public class CoreUserRegisterController {
  private final CoreUserRegister register;

  public CoreUserRegisterController(CoreUserRegister register) {
    this.register = register;
  }

  @RequiresPermission(
      value = "CORE_USER_MANAGE",
      name = "Manage users",
      risk = PermissionRisk.ELEVATED)
  @GetMapping({"/users", "/registers/users"})
  public CoreRegisterPage<CoreUserSummary> users(@RequestParam Map<String, String> params) {
    return register.users(params);
  }

  @RequiresPermission(
      value = "CORE_USER_MANAGE",
      name = "Manage users",
      risk = PermissionRisk.ELEVATED)
  @GetMapping("/lookups/users")
  public CoreRegisterPage<UserChoice> lookup(@RequestParam Map<String, String> params) {
    return register.lookup(params, false);
  }

  @PreAuthorize("hasAuthority('PERM_CORE_AUTHORIZATION_ASSIGN')")
  @DeclaresPermissions(existingOnly = true, value = "CORE_AUTHORIZATION_ASSIGN")
  @GetMapping({"/authorization/principals/users", "/lookups/userPrincipals"})
  public CoreRegisterPage<UserChoice> principals(@RequestParam Map<String, String> params) {
    return register.lookup(params, true);
  }
}
