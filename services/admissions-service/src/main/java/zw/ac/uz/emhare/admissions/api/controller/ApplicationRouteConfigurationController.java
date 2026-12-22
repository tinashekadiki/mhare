package zw.ac.uz.emhare.admissions.api.controller;

import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import zw.ac.uz.emhare.admissions.api.model.ConfigureApplicationRouteRequest;
import zw.ac.uz.emhare.admissions.api.model.CreateConfiguredApplicationTypeRequest;
import zw.ac.uz.emhare.admissions.application.ApplicationRouteConfigurationService;
import zw.ac.uz.emhare.admissions.application.ApplicationRouteConfigurationSummary;
import zw.ac.uz.emhare.admissions.application.ApplicationTypeSetupService;
import zw.ac.uz.emhare.admissions.integration.CoreIdentityClient;
import zw.ac.uz.emhare.common.security.permission.PermissionGroup;
import zw.ac.uz.emhare.common.security.permission.PermissionRisk;
import zw.ac.uz.emhare.common.security.permission.RequiresPermission;

/**
 * @author Tinashe K
 */
@RestController
@PermissionGroup(code = "ADMISSIONS_APPLICATION_ROUTES", name = "Application routes")
@RequestMapping("/api/admissions/application-types")
public class ApplicationRouteConfigurationController {
  private final ApplicationRouteConfigurationService service;
  private final ApplicationTypeSetupService setup;
  private final CoreIdentityClient coreIdentityClient;

  public ApplicationRouteConfigurationController(
      ApplicationRouteConfigurationService service,
      ApplicationTypeSetupService setup,
      CoreIdentityClient coreIdentityClient) {
    this.setup = setup;
    this.service = service;
    this.coreIdentityClient = coreIdentityClient;
  }

  @org.springframework.security.access.prepost.PreAuthorize(
      "hasAnyAuthority('PERM_ADMISSIONS_SETUP_MANAGE', 'PERM_ACADEMIC_SETUP_INTAKE_OPEN')")
  @zw.ac.uz.emhare.common.security.permission.DeclaresPermissions({
    "ADMISSIONS_SETUP_MANAGE",
    "ACADEMIC_SETUP_INTAKE_OPEN"
  })
  @GetMapping("/{applicationTypeId}/route-configuration")
  public ApplicationRouteConfigurationSummary configuration(
      @PathVariable("applicationTypeId") UUID applicationTypeId) {
    return service.configuration(applicationTypeId);
  }

  @RequiresPermission(
      value = "ADMISSIONS_SETUP_MANAGE",
      name = "Manage admissions setup",
      risk = PermissionRisk.ELEVATED)
  @PutMapping("/{applicationTypeId}/route-configuration")
  public ApplicationRouteConfigurationSummary configure(
      Authentication authentication,
      @PathVariable("applicationTypeId") UUID applicationTypeId,
      @Valid @RequestBody ConfigureApplicationRouteRequest request) {
    return service.configure(
        applicationTypeId,
        coreIdentityClient.syncCurrentUser(authentication).user().id(),
        request,
        authorization(authentication));
  }

  @RequiresPermission(
      value = "ADMISSIONS_SETUP_MANAGE",
      name = "Manage admissions setup",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/configured")
  @ResponseStatus(HttpStatus.CREATED)
  public ApplicationRouteConfigurationSummary create(
      Authentication authentication,
      @Valid @RequestBody CreateConfiguredApplicationTypeRequest request) {
    return setup.create(
        request,
        coreIdentityClient.syncCurrentUser(authentication).user().id(),
        authorization(authentication));
  }

  private String authorization(Authentication authentication) {
    return authentication instanceof JwtAuthenticationToken jwt
        ? "Bearer " + jwt.getToken().getTokenValue()
        : null;
  }
}
