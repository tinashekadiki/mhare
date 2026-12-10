package zw.ac.uz.emhare.admissions.api.controller;

import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import zw.ac.uz.emhare.admissions.application.AdmissionsIntakeReadinessService;
import zw.ac.uz.emhare.common.admissions.IntakeOpeningRequest;
import zw.ac.uz.emhare.common.security.permission.*;

/**
 * Published setup that Academic Setup must validate before it opens an intake. @author Tinashe K
 */
@RestController
@RequestMapping("/api/admissions/intakes")
@PermissionGroup(code = "ADMISSIONS_APPLICATION_ROUTES", name = "Application routes")
public class AdmissionsIntakeReadinessController {
  private final AdmissionsIntakeReadinessService service;

  public AdmissionsIntakeReadinessController(AdmissionsIntakeReadinessService service) {
    this.service = service;
  }

  @PostMapping("/opening-readiness")
  @PreAuthorize("hasAnyAuthority('PERM_ACADEMIC_SETUP_INTAKE_OPEN','PERM_ADMISSIONS_SETUP_MANAGE')")
  @DeclaresPermissions({"ACADEMIC_SETUP_INTAKE_OPEN", "ADMISSIONS_SETUP_MANAGE"})
  public List<String> readiness(
      JwtAuthenticationToken authentication, @RequestBody IntakeOpeningRequest request) {
    return service.blockers(request, "Bearer " + authentication.getToken().getTokenValue());
  }
}
