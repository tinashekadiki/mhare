package zw.ac.uz.emhare.admissions.api.controller;

import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import zw.ac.uz.emhare.admissions.api.model.ConfigureAdmissionQuotasRequest;
import zw.ac.uz.emhare.admissions.application.AdmissionQuotaConfigurationService;
import zw.ac.uz.emhare.admissions.application.AdmissionQuotaSummary;
import zw.ac.uz.emhare.admissions.integration.CoreIdentityClient;
import zw.ac.uz.emhare.common.security.permission.PermissionGroup;
import zw.ac.uz.emhare.common.security.permission.PermissionRisk;
import zw.ac.uz.emhare.common.security.permission.RequiresPermission;

/**
 * @author Tinashe K
 */
@RestController
@PermissionGroup(code = "ADMISSIONS_PROGRAMME_QUOTAS", name = "Programme quotas")
@RequestMapping("/api/admissions/intakes/{intakeId}/programme-quotas")
public class AdmissionQuotaConfigurationController {
  private final AdmissionQuotaConfigurationService service;
  private final CoreIdentityClient coreIdentityClient;

  public AdmissionQuotaConfigurationController(
      AdmissionQuotaConfigurationService service, CoreIdentityClient coreIdentityClient) {
    this.service = service;
    this.coreIdentityClient = coreIdentityClient;
  }

  @org.springframework.security.access.prepost.PreAuthorize(
      "hasAnyAuthority('PERM_ADMISSIONS_SETUP_MANAGE', 'PERM_ACADEMIC_SETUP_INTAKE_OPEN')")
  @zw.ac.uz.emhare.common.security.permission.DeclaresPermissions({
    "ADMISSIONS_SETUP_MANAGE",
    "ACADEMIC_SETUP_INTAKE_OPEN"
  })
  @GetMapping
  public List<AdmissionQuotaSummary> current(
      @PathVariable("intakeId") UUID intakeId,
      @org.springframework.web.bind.annotation.RequestParam("programmeIds")
          List<UUID> programmeIds) {
    return service.current(intakeId, programmeIds);
  }

  @RequiresPermission(
      value = "ADMISSIONS_SETUP_MANAGE",
      name = "Manage admissions setup",
      risk = PermissionRisk.ELEVATED)
  @PutMapping
  public List<AdmissionQuotaSummary> configure(
      Authentication authentication,
      @PathVariable("intakeId") UUID intakeId,
      @Valid @RequestBody ConfigureAdmissionQuotasRequest request) {
    UUID actorUserId = coreIdentityClient.syncCurrentUser(authentication).user().id();
    return service.configure(intakeId, actorUserId, request);
  }

  @RequiresPermission(
      value = "ADMISSIONS_SETUP_MANAGE",
      name = "Manage admissions setup",
      risk = PermissionRisk.ELEVATED)
  @PatchMapping
  public List<AdmissionQuotaSummary> updateGeneral(
      Authentication authentication,
      @PathVariable("intakeId") UUID intakeId,
      @Valid @RequestBody ConfigureAdmissionQuotasRequest request) {
    UUID actorUserId = coreIdentityClient.syncCurrentUser(authentication).user().id();
    return service.updateGeneral(intakeId, actorUserId, request);
  }
}
