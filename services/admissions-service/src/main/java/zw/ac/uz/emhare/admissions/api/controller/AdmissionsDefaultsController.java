package zw.ac.uz.emhare.admissions.api.controller;

import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import zw.ac.uz.emhare.admissions.api.model.UpdateApplicationNumberDefaultsRequest;
import zw.ac.uz.emhare.admissions.application.ApplicationNumberDefaultsService;
import zw.ac.uz.emhare.admissions.application.ApplicationNumberDefaultsService.Settings;
import zw.ac.uz.emhare.common.security.permission.PermissionGroup;
import zw.ac.uz.emhare.common.security.permission.PermissionRisk;
import zw.ac.uz.emhare.common.security.permission.RequiresPermission;

/**
 * @author Tinashe K
 */
@RestController
@PermissionGroup(code = "ADMISSIONS_APPLICATIONS", name = "Applications")
@RequestMapping("/api/admissions/defaults/application-number")
public class AdmissionsDefaultsController {
  private final ApplicationNumberDefaultsService defaults;

  public AdmissionsDefaultsController(ApplicationNumberDefaultsService defaults) {
    this.defaults = defaults;
  }

  @GetMapping
  @RequiresPermission(
      value = "ADMISSIONS_SETUP_MANAGE",
      name = "Manage admissions setup",
      risk = PermissionRisk.ELEVATED)
  public Settings current() {
    return defaults.current();
  }

  @PutMapping
  @RequiresPermission(
      value = "ADMISSIONS_SETUP_MANAGE",
      name = "Manage admissions setup",
      risk = PermissionRisk.ELEVATED)
  public Settings update(@Valid @RequestBody UpdateApplicationNumberDefaultsRequest request) {
    return defaults.update(request.prefix(), request.sequenceDigits(), request.version());
  }
}
