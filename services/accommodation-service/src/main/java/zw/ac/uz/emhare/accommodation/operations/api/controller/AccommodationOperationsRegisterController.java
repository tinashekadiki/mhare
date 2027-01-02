package zw.ac.uz.emhare.accommodation.operations.api.controller;

import java.util.Map;
import org.springframework.web.bind.annotation.*;
import zw.ac.uz.emhare.accommodation.operations.AccommodationOperationsRegister;
import zw.ac.uz.emhare.common.persistence.CampusRegister;
import zw.ac.uz.emhare.common.security.RegistrationNumberLookup;
import zw.ac.uz.emhare.common.security.permission.PermissionGroup;
import zw.ac.uz.emhare.common.security.permission.RequiresPermission;

/**
 * @author Tinashe K
 */
@RestController
@PermissionGroup(code = "ACCOMMODATION_OPERATIONS", name = "Accommodation operations")
@RequestMapping("/api/accommodation/operations")
public class AccommodationOperationsRegisterController {
  private final AccommodationOperationsRegister register;

  public AccommodationOperationsRegisterController(AccommodationOperationsRegister register) {
    this.register = register;
  }

  @RequiresPermission(value = "ACCOMMODATION_OPERATION_READ", name = "View accommodation operation")
  @GetMapping("/registers/summary")
  @RegistrationNumberLookup
  public Map<String, Map<String, Long>> summary(@RequestParam Map<String, String> params) {
    return register.summary(params);
  }

  @RequiresPermission(value = "ACCOMMODATION_OPERATION_READ", name = "View accommodation operation")
  @GetMapping("/registers/{resource}")
  @RegistrationNumberLookup(resources = {"applications", "allocations"})
  public CampusRegister.Page page(
      @PathVariable String resource, @RequestParam Map<String, String> params) {
    return register.page(resource, params, false);
  }

  @RequiresPermission(value = "ACCOMMODATION_OPERATION_READ", name = "View accommodation operation")
  @GetMapping("/lookups/{resource}")
  @RegistrationNumberLookup(resources = {"applications", "allocations"})
  public CampusRegister.Page lookup(
      @PathVariable String resource, @RequestParam Map<String, String> params) {
    return register.page(resource, params, true);
  }
}
