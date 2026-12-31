package zw.ac.uz.emhare.coreidentity.api.controller;

import java.util.Map;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import zw.ac.uz.emhare.common.security.permission.PermissionGroup;
import zw.ac.uz.emhare.common.security.permission.RequiresPermission;
import zw.ac.uz.emhare.coreidentity.CoreRegisterPage;
import zw.ac.uz.emhare.coreidentity.audit.CoreEventRegister;
import zw.ac.uz.emhare.coreidentity.audit.CoreEventRegister.AuditRow;
import zw.ac.uz.emhare.coreidentity.audit.CoreEventRegister.LoginRow;

/**
 * @author Tinashe K
 */
@RestController
@RequestMapping("/api/core/registers")
@PermissionGroup(code = "CORE_ADMINISTRATION", name = "Core administration")
public class CoreEventRegisterController {
  private final CoreEventRegister register;

  public CoreEventRegisterController(CoreEventRegister register) {
    this.register = register;
  }

  @RequiresPermission(value = "CORE_AUDIT_READ", name = "Read Core audit records")
  @GetMapping("/auditEvents")
  public CoreRegisterPage<AuditRow> auditEvents(@RequestParam Map<String, String> params) {
    return register.auditEvents(params);
  }

  @RequiresPermission(value = "CORE_AUDIT_READ", name = "Read Core audit records")
  @GetMapping("/loginEvents")
  public CoreRegisterPage<LoginRow> loginEvents(@RequestParam Map<String, String> params) {
    return register.loginEvents(params);
  }

  @RequiresPermission(value = "CORE_AUDIT_READ", name = "Read Core audit records")
  @GetMapping("/userLoginEvents")
  public CoreRegisterPage<CoreEventRegister.UserLoginRow> userLoginEvents(
      @RequestParam UUID userId, @RequestParam Map<String, String> params) {
    return register.userLoginEvents(userId, params);
  }
}
