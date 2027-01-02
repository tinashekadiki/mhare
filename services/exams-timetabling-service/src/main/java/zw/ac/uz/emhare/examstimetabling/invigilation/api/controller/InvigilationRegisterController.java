package zw.ac.uz.emhare.examstimetabling.invigilation.api.controller;

import java.util.Map;
import org.springframework.web.bind.annotation.*;
import zw.ac.uz.emhare.common.persistence.CampusRegister;
import zw.ac.uz.emhare.common.security.RegistrationNumberLookup;
import zw.ac.uz.emhare.common.security.permission.PermissionGroup;
import zw.ac.uz.emhare.common.security.permission.RequiresPermission;
import zw.ac.uz.emhare.examstimetabling.invigilation.InvigilationRegister;

/**
 * @author Tinashe K
 */
@RestController
@PermissionGroup(code = "EXAMS_INVIGILATION", name = "Invigilation")
@RequestMapping("/api/exams/invigilation")
public class InvigilationRegisterController {
  private final InvigilationRegister register;

  public InvigilationRegisterController(InvigilationRegister register) {
    this.register = register;
  }

  @RequiresPermission(value = "EXAMS_INVIGILATION_READ", name = "View exam invigilation")
  @GetMapping("/registers/rooms")
  public CampusRegister.SummaryPage rooms(@RequestParam Map<String, String> params) {
    return register.rooms(params);
  }

  @RequiresPermission(value = "EXAMS_INVIGILATION_READ", name = "View exam invigilation")
  @GetMapping("/registers/attendance")
  @RegistrationNumberLookup
  public CampusRegister.Page attendance(@RequestParam Map<String, String> params) {
    return register.attendance(params, false);
  }

  @RequiresPermission(value = "EXAMS_INVIGILATION_READ", name = "View exam invigilation")
  @GetMapping("/lookups/candidates")
  @RegistrationNumberLookup
  public CampusRegister.Page candidates(@RequestParam Map<String, String> params) {
    return register.attendance(params, true);
  }

  @RequiresPermission(value = "EXAMS_INVIGILATION_READ", name = "View exam invigilation")
  @GetMapping("/registers/incidents")
  public CampusRegister.Page incidents(@RequestParam Map<String, String> params) {
    return register.incidents(params);
  }
}
