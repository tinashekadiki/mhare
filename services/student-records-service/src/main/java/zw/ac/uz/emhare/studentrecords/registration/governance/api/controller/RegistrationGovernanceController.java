package zw.ac.uz.emhare.studentrecords.registration.governance.api.controller;

import jakarta.validation.Valid;
import java.net.URI;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import zw.ac.uz.emhare.common.persistence.RegisterQuery;
import zw.ac.uz.emhare.common.security.EmhareCurrentUserResolver;
import zw.ac.uz.emhare.common.security.RegistrationNumberLookup;
import zw.ac.uz.emhare.common.security.permission.DeclaresPermissions;
import zw.ac.uz.emhare.common.security.permission.PermissionGroup;
import zw.ac.uz.emhare.common.security.permission.PermissionRisk;
import zw.ac.uz.emhare.common.security.permission.RequiresPermission;
import zw.ac.uz.emhare.studentrecords.registration.governance.RegistrationOverrideService;
import zw.ac.uz.emhare.studentrecords.registration.governance.RegistrationWindowAdministrationService;
import zw.ac.uz.emhare.studentrecords.registration.governance.api.model.RegistrationGovernanceRequests.CreateWindow;
import zw.ac.uz.emhare.studentrecords.registration.governance.api.model.RegistrationGovernanceRequests.GovernanceDecision;
import zw.ac.uz.emhare.studentrecords.registration.governance.api.model.RegistrationGovernanceRequests.RequestOverride;
import zw.ac.uz.emhare.studentrecords.registration.governance.api.model.RegistrationOverrideSummary;
import zw.ac.uz.emhare.studentrecords.registration.governance.api.model.RegistrationWindowSummary;

/** Administrative registration policy and override workspace API. @author Tinashe K */
@RestController
@PermissionGroup(code = "STUDENT_RECORDS_REGISTRATION_GOVERNANCE", name = "Registration governance")
@RequestMapping("/api/student-records/registration-governance")
public class RegistrationGovernanceController {
  private static final String WINDOW_MANAGE =
      "@studentRecordsRbac.has(authentication, 'STUDENT_RECORDS_REGISTRATION_WINDOW_MANAGE')";
  private static final String WINDOW_APPROVE =
      "@studentRecordsRbac.has(authentication, 'STUDENT_RECORDS_REGISTRATION_WINDOW_APPROVE')";
  private static final String OVERRIDE_REQUEST =
      "@studentRecordsRbac.has(authentication, 'STUDENT_RECORDS_REGISTRATION_OVERRIDE_REQUEST')";
  private static final String OVERRIDE_APPROVE =
      "@studentRecordsRbac.has(authentication, 'STUDENT_RECORDS_REGISTRATION_OVERRIDE_APPROVE')";

  private final RegistrationWindowAdministrationService windowService;
  private final RegistrationOverrideService overrideService;
  private final EmhareCurrentUserResolver currentUserResolver;

  public RegistrationGovernanceController(
      RegistrationWindowAdministrationService windowService,
      RegistrationOverrideService overrideService,
      EmhareCurrentUserResolver currentUserResolver) {
    this.windowService = windowService;
    this.overrideService = overrideService;
    this.currentUserResolver = currentUserResolver;
  }

  @PreAuthorize(
      "hasAuthority('PERM_STUDENT_RECORDS_REGISTRATION_WINDOW_MANAGE') or"
          + " hasAuthority('PERM_STUDENT_RECORDS_REGISTRATION_WINDOW_APPROVE') or"
          + " hasAuthority('PERM_STUDENT_RECORDS_REGISTRATION_OVERRIDE_REQUEST') or"
          + " hasAuthority('PERM_STUDENT_RECORDS_REGISTRATION_OVERRIDE_APPROVE')")
  @DeclaresPermissions({
    "STUDENT_RECORDS_REGISTRATION_WINDOW_MANAGE",
    "STUDENT_RECORDS_REGISTRATION_WINDOW_APPROVE",
    "STUDENT_RECORDS_REGISTRATION_OVERRIDE_REQUEST",
    "STUDENT_RECORDS_REGISTRATION_OVERRIDE_APPROVE"
  })
  @GetMapping("/windows")
  public Page<RegistrationWindowSummary> windows(
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "25") int size,
      @RequestParam Map<String, String> parameters) {
    return windowService.list(RegisterQuery.page(page, size), parameters);
  }

  @RequiresPermission(
      value = "STUDENT_RECORDS_REGISTRATION_WINDOW_MANAGE",
      name = "Student records registration window manage",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/windows")
  public ResponseEntity<RegistrationWindowSummary> createWindow(
      Authentication authentication, @Valid @RequestBody CreateWindow request) {
    RegistrationWindowSummary created = windowService.create(request, actor(authentication));
    return ResponseEntity.created(
            URI.create("/api/student-records/registration-governance/windows/" + created.id()))
        .body(created);
  }

  @RequiresPermission(
      value = "STUDENT_RECORDS_REGISTRATION_WINDOW_APPROVE",
      name = "Student records registration window approve",
      risk = PermissionRisk.CRITICAL)
  @PostMapping("/windows/{windowId}/activate")
  public RegistrationWindowSummary activateWindow(
      Authentication authentication,
      @PathVariable UUID windowId,
      @Valid @RequestBody GovernanceDecision request) {
    return windowService.activate(
        windowId, request.expectedVersion(), request.reason(), actor(authentication));
  }

  @RequiresPermission(
      value = "STUDENT_RECORDS_REGISTRATION_WINDOW_MANAGE",
      name = "Student records registration window manage",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/windows/{windowId}/retire")
  public RegistrationWindowSummary retireWindow(
      Authentication authentication,
      @PathVariable UUID windowId,
      @Valid @RequestBody GovernanceDecision request) {
    return windowService.retire(
        windowId, request.expectedVersion(), request.reason(), actor(authentication));
  }

  @PreAuthorize(
      "hasAuthority('PERM_STUDENT_RECORDS_REGISTRATION_OVERRIDE_REQUEST') or"
          + " hasAuthority('PERM_STUDENT_RECORDS_REGISTRATION_OVERRIDE_APPROVE')")
  @DeclaresPermissions({
    "STUDENT_RECORDS_REGISTRATION_OVERRIDE_REQUEST",
    "STUDENT_RECORDS_REGISTRATION_OVERRIDE_APPROVE"
  })
  @GetMapping("/overrides")
  @RegistrationNumberLookup
  public Page<RegistrationOverrideSummary> overrides(
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "25") int size,
      @RequestParam Map<String, String> parameters) {
    return overrideService.list(RegisterQuery.page(page, size), parameters);
  }

  @RequiresPermission(
      value = "STUDENT_RECORDS_REGISTRATION_OVERRIDE_REQUEST",
      name = "Student records registration override request",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/overrides")
  public ResponseEntity<RegistrationOverrideSummary> requestOverride(
      Authentication authentication, @Valid @RequestBody RequestOverride request) {
    RegistrationOverrideSummary created = overrideService.request(request, actor(authentication));
    return ResponseEntity.created(
            URI.create("/api/student-records/registration-governance/overrides/" + created.id()))
        .body(created);
  }

  @RequiresPermission(
      value = "STUDENT_RECORDS_REGISTRATION_OVERRIDE_APPROVE",
      name = "Student records registration override approve",
      risk = PermissionRisk.CRITICAL)
  @PostMapping("/overrides/{overrideId}/approve")
  public RegistrationOverrideSummary approveOverride(
      Authentication authentication,
      @PathVariable UUID overrideId,
      @Valid @RequestBody GovernanceDecision request) {
    return overrideService.approve(
        overrideId, request.expectedVersion(), request.reason(), actor(authentication));
  }

  @RequiresPermission(
      value = "STUDENT_RECORDS_REGISTRATION_OVERRIDE_APPROVE",
      name = "Student records registration override approve",
      risk = PermissionRisk.CRITICAL)
  @PostMapping("/overrides/{overrideId}/reject")
  public RegistrationOverrideSummary rejectOverride(
      Authentication authentication,
      @PathVariable UUID overrideId,
      @Valid @RequestBody GovernanceDecision request) {
    return overrideService.reject(
        overrideId, request.expectedVersion(), request.reason(), actor(authentication));
  }

  private UUID actor(Authentication authentication) {
    return currentUserResolver
        .fromAuthentication(authentication)
        .orElseThrow(() -> new IllegalStateException("Authenticated user is required."))
        .auditUserId();
  }
}
