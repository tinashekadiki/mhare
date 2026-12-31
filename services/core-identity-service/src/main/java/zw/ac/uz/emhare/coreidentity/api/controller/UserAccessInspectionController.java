package zw.ac.uz.emhare.coreidentity.api.controller;

import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import zw.ac.uz.emhare.common.security.permission.DeclaresPermissions;
import zw.ac.uz.emhare.common.security.permission.PermissionGroup;
import zw.ac.uz.emhare.coreidentity.authorization.UserAccessInspection;

/** Read-only effective access on the selected account. @author Tinashe K */
@RestController
@PermissionGroup(code = "CORE_ROLES_AND_ACCESS", name = "Roles and access")
public class UserAccessInspectionController {
  private final UserAccessInspection inspection;

  public UserAccessInspectionController(UserAccessInspection inspection) {
    this.inspection = inspection;
  }

  @PreAuthorize(
      "hasAuthority('PERM_CORE_AUTHORIZATION_ROLE_MANAGE') or hasAuthority('PERM_CORE_AUTHORIZATION_ASSIGN')")
  @DeclaresPermissions({"CORE_AUTHORIZATION_ROLE_MANAGE", "CORE_AUTHORIZATION_ASSIGN"})
  @GetMapping("/api/core/users/{userId}/effective-access")
  public UserAccessInspection.Result inspect(@PathVariable("userId") UUID userId) {
    return inspection.inspect(userId);
  }
}
