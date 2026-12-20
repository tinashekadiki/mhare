package zw.ac.uz.emhare.admissions.api.controller;

import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import zw.ac.uz.emhare.admissions.application.AdmissionsRouteRegister;
import zw.ac.uz.emhare.common.security.permission.DeclaresPermissions;
import zw.ac.uz.emhare.common.security.permission.PermissionGroup;

/**
 * @author Tinashe K
 */
@RestController
@PermissionGroup(code = "ADMISSIONS_SELECTION_AND_OFFERS", name = "Selection and offers")
@RequestMapping("/api/admissions")
public class AdmissionsRouteRegisterController {
  private final AdmissionsRouteRegister register;

  public AdmissionsRouteRegisterController(AdmissionsRouteRegister register) {
    this.register = register;
  }

  @PreAuthorize(
      "hasAnyAuthority('PERM_ADMISSIONS_SETUP_MANAGE', 'PERM_ACADEMIC_SETUP_INTAKE_OPEN')")
  @DeclaresPermissions({"ADMISSIONS_SETUP_MANAGE", "ACADEMIC_SETUP_INTAKE_OPEN"})
  @GetMapping("/registers/applicationTypes")
  public AdmissionsRouteRegister.Routes routes(
      @RequestParam Map<String, String> params,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "25") int size) {
    return register.routes(params, page, size);
  }

  @PreAuthorize(
      "hasAnyAuthority('PERM_ADMISSIONS_SETUP_MANAGE', 'PERM_ACADEMIC_SETUP_INTAKE_OPEN')")
  @DeclaresPermissions({"ADMISSIONS_SETUP_MANAGE", "ACADEMIC_SETUP_INTAKE_OPEN"})
  @GetMapping("/lookups/applicationTypes")
  public AdmissionsRouteRegister.Options options(
      @RequestParam Map<String, String> params,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "25") int size) {
    return register.options(params, page, size);
  }
}
