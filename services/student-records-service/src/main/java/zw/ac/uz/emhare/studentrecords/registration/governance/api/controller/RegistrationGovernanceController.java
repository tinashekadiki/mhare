package zw.ac.uz.emhare.studentrecords.registration.governance.api.controller;

import jakarta.validation.Valid;
import java.net.URI;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import zw.ac.uz.emhare.common.security.EmhareCurrentUserResolver;
import zw.ac.uz.emhare.studentrecords.registration.governance.RegistrationOverrideService;
import zw.ac.uz.emhare.studentrecords.registration.governance.RegistrationWindowAdministrationService;
import zw.ac.uz.emhare.studentrecords.registration.governance.api.model.RegistrationGovernanceRequests.CreateWindow;
import zw.ac.uz.emhare.studentrecords.registration.governance.api.model.RegistrationGovernanceRequests.GovernanceDecision;
import zw.ac.uz.emhare.studentrecords.registration.governance.api.model.RegistrationGovernanceRequests.RequestOverride;
import zw.ac.uz.emhare.studentrecords.registration.governance.api.model.RegistrationOverrideSummary;
import zw.ac.uz.emhare.studentrecords.registration.governance.api.model.RegistrationWindowSummary;

/** Administrative registration policy and override workspace API. @author Tinashe K */
@RestController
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

  @GetMapping("/windows")
  @PreAuthorize(
      WINDOW_MANAGE
          + " or "
          + WINDOW_APPROVE
          + " or "
          + OVERRIDE_REQUEST
          + " or "
          + OVERRIDE_APPROVE)
  public Page<RegistrationWindowSummary> windows(@PageableDefault(size = 20) Pageable pageable) {
    return windowService.list(pageable);
  }

  @PostMapping("/windows")
  @PreAuthorize(WINDOW_MANAGE)
  public ResponseEntity<RegistrationWindowSummary> createWindow(
      Authentication authentication, @Valid @RequestBody CreateWindow request) {
    RegistrationWindowSummary created = windowService.create(request, actor(authentication));
    return ResponseEntity.created(
            URI.create("/api/student-records/registration-governance/windows/" + created.id()))
        .body(created);
  }

  @PostMapping("/windows/{windowId}/activate")
  @PreAuthorize(WINDOW_APPROVE)
  public RegistrationWindowSummary activateWindow(
      Authentication authentication,
      @PathVariable UUID windowId,
      @Valid @RequestBody GovernanceDecision request) {
    return windowService.activate(
        windowId, request.expectedVersion(), request.reason(), actor(authentication));
  }

  @PostMapping("/windows/{windowId}/retire")
  @PreAuthorize(WINDOW_MANAGE)
  public RegistrationWindowSummary retireWindow(
      Authentication authentication,
      @PathVariable UUID windowId,
      @Valid @RequestBody GovernanceDecision request) {
    return windowService.retire(
        windowId, request.expectedVersion(), request.reason(), actor(authentication));
  }

  @GetMapping("/overrides")
  @PreAuthorize(OVERRIDE_REQUEST + " or " + OVERRIDE_APPROVE)
  public Page<RegistrationOverrideSummary> overrides(
      @PageableDefault(size = 20) Pageable pageable) {
    return overrideService.list(pageable);
  }

  @PostMapping("/overrides")
  @PreAuthorize(OVERRIDE_REQUEST)
  public ResponseEntity<RegistrationOverrideSummary> requestOverride(
      Authentication authentication, @Valid @RequestBody RequestOverride request) {
    RegistrationOverrideSummary created = overrideService.request(request, actor(authentication));
    return ResponseEntity.created(
            URI.create("/api/student-records/registration-governance/overrides/" + created.id()))
        .body(created);
  }

  @PostMapping("/overrides/{overrideId}/approve")
  @PreAuthorize(OVERRIDE_APPROVE)
  public RegistrationOverrideSummary approveOverride(
      Authentication authentication,
      @PathVariable UUID overrideId,
      @Valid @RequestBody GovernanceDecision request) {
    return overrideService.approve(
        overrideId, request.expectedVersion(), request.reason(), actor(authentication));
  }

  @PostMapping("/overrides/{overrideId}/reject")
  @PreAuthorize(OVERRIDE_APPROVE)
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
