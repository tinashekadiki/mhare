package zw.ac.uz.emhare.dining.operations.api.controller;

import java.util.Map;
import org.springframework.web.bind.annotation.*;
import zw.ac.uz.emhare.common.persistence.CampusRegister;
import zw.ac.uz.emhare.common.security.RegistrationNumberLookup;
import zw.ac.uz.emhare.common.security.permission.PermissionGroup;
import zw.ac.uz.emhare.common.security.permission.RequiresPermission;
import zw.ac.uz.emhare.dining.operations.DiningOperationsRegister;

/**
 * @author Tinashe K
 */
@RestController
@PermissionGroup(code = "DINING_OPERATIONS", name = "Dining operations")
@RequestMapping("/api/dining/operations")
public class DiningOperationsRegisterController {
  private final DiningOperationsRegister register;

  public DiningOperationsRegisterController(DiningOperationsRegister register) {
    this.register = register;
  }

  @RequiresPermission(value = "DINING_OPERATION_READ", name = "View dining operation")
  @GetMapping("/registers/summary")
  @RegistrationNumberLookup
  public Map<String, Map<String, Long>> summary(@RequestParam Map<String, String> params) {
    return register.summary(params);
  }

  @RequiresPermission(value = "DINING_OPERATION_READ", name = "View dining operation")
  @GetMapping("/registers/{resource}")
  @RegistrationNumberLookup(resources = {"assignments", "dietaryRequirements", "attendanceEvents"})
  public CampusRegister.Page page(
      @PathVariable String resource, @RequestParam Map<String, String> params) {
    return register.page(resource, params, false);
  }

  @RequiresPermission(value = "DINING_OPERATION_READ", name = "View dining operation")
  @GetMapping("/lookups/{resource}")
  @RegistrationNumberLookup(resources = {"assignments", "dietaryRequirements", "attendanceEvents"})
  public CampusRegister.Page lookup(
      @PathVariable String resource, @RequestParam Map<String, String> params) {
    return register.page(resource, params, true);
  }
}
