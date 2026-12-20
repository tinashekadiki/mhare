package zw.ac.uz.emhare.admissions.api.controller;

import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import zw.ac.uz.emhare.admissions.api.model.IntakeCoverageRequest;
import zw.ac.uz.emhare.admissions.application.IntakeCoverageService;
import zw.ac.uz.emhare.common.security.permission.DeclaresPermissions;
import zw.ac.uz.emhare.common.security.permission.PermissionGroup;

/**
 * @author Tinashe K
 */
@RestController
@RequestMapping("/api/admissions/intakes")
@PermissionGroup(code = "ADMISSIONS_APPLICATION_ROUTES", name = "Application routes")
public class IntakeCoverageController {
  private final IntakeCoverageService service;

  public IntakeCoverageController(IntakeCoverageService service) {
    this.service = service;
  }

  @PostMapping("/coverage")
  @PreAuthorize("hasAnyAuthority('PERM_ACADEMIC_SETUP_INTAKE_OPEN','PERM_ADMISSIONS_SETUP_MANAGE')")
  @DeclaresPermissions({"ACADEMIC_SETUP_INTAKE_OPEN", "ADMISSIONS_SETUP_MANAGE"})
  public IntakeCoverageService.Summary coverage(@Valid @RequestBody IntakeCoverageRequest request) {
    return service.coverage(request);
  }
}
