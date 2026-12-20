package zw.ac.uz.emhare.accommodation.setup.api.controller;

import java.util.Map;
import org.springframework.web.bind.annotation.*;
import zw.ac.uz.emhare.accommodation.setup.AccommodationSetupRegister;
import zw.ac.uz.emhare.common.persistence.CampusRegister;
import zw.ac.uz.emhare.common.security.permission.PermissionGroup;
import zw.ac.uz.emhare.common.security.permission.RequiresPermission;

/**
 * @author Tinashe K
 */
@RestController
@PermissionGroup(code = "ACCOMMODATION_SETUP", name = "Accommodation setup")
@RequestMapping("/api/accommodation/setup")
public class AccommodationSetupRegisterController {
  private final AccommodationSetupRegister register;

  public AccommodationSetupRegisterController(AccommodationSetupRegister register) {
    this.register = register;
  }

  @RequiresPermission(value = "ACCOMMODATION_SETUP_READ", name = "View accommodation setup")
  @GetMapping("/registers/summary")
  public Map<String, Map<String, Long>> summary(@RequestParam Map<String, String> params) {
    return register.summary(params);
  }

  @RequiresPermission(value = "ACCOMMODATION_SETUP_READ", name = "View accommodation setup")
  @GetMapping("/registers/{resource}")
  public CampusRegister.Page page(
      @PathVariable String resource, @RequestParam Map<String, String> params) {
    return register.page(resource, params, false);
  }

  @RequiresPermission(value = "ACCOMMODATION_SETUP_READ", name = "View accommodation setup")
  @GetMapping("/lookups/{resource}")
  public CampusRegister.Page lookup(
      @PathVariable String resource, @RequestParam Map<String, String> params) {
    return register.page(resource, params, true);
  }
}
