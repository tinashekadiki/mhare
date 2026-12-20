package zw.ac.uz.emhare.dining.setup.api.controller;

import java.util.Map;
import org.springframework.web.bind.annotation.*;
import zw.ac.uz.emhare.common.persistence.CampusRegister;
import zw.ac.uz.emhare.common.security.permission.PermissionGroup;
import zw.ac.uz.emhare.common.security.permission.RequiresPermission;
import zw.ac.uz.emhare.dining.setup.DiningSetupRegister;

/**
 * @author Tinashe K
 */
@RestController
@PermissionGroup(code = "DINING_SETUP", name = "Dining setup")
@RequestMapping("/api/dining/setup")
public class DiningSetupRegisterController {
  private final DiningSetupRegister register;

  public DiningSetupRegisterController(DiningSetupRegister register) {
    this.register = register;
  }

  @RequiresPermission(value = "DINING_SETUP_READ", name = "View dining setup")
  @GetMapping("/registers/summary")
  public Map<String, Map<String, Long>> summary(@RequestParam Map<String, String> params) {
    return register.summary(params);
  }

  @RequiresPermission(value = "DINING_SETUP_READ", name = "View dining setup")
  @GetMapping("/registers/{resource}")
  public CampusRegister.Page page(
      @PathVariable String resource, @RequestParam Map<String, String> params) {
    return register.page(resource, params, false);
  }

  @RequiresPermission(value = "DINING_SETUP_READ", name = "View dining setup")
  @GetMapping("/lookups/{resource}")
  public CampusRegister.Page lookup(
      @PathVariable String resource, @RequestParam Map<String, String> params) {
    return register.page(resource, params, true);
  }
}
