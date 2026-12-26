package zw.ac.uz.emhare.studentrecords.registration.api.controller;

import jakarta.validation.Valid;
import java.net.URI;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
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
import org.springframework.web.server.ResponseStatusException;
import zw.ac.uz.emhare.common.persistence.AuditDescription;
import zw.ac.uz.emhare.common.security.EmhareCurrentUserResolver;
import zw.ac.uz.emhare.common.security.permission.DeclaresPermissions;
import zw.ac.uz.emhare.common.security.permission.PermissionGroup;
import zw.ac.uz.emhare.common.security.permission.PermissionRisk;
import zw.ac.uz.emhare.common.security.permission.RequiresPermission;
import zw.ac.uz.emhare.common.security.permission.SelfServiceEndpoint;
import zw.ac.uz.emhare.studentrecords.integration.CoreIdentityClient;
import zw.ac.uz.emhare.studentrecords.registration.*;
import zw.ac.uz.emhare.studentrecords.registration.RegistrationSummary;
import zw.ac.uz.emhare.studentrecords.registration.StudentRegistrationService;
import zw.ac.uz.emhare.studentrecords.registration.api.model.*;
import zw.ac.uz.emhare.studentrecords.registration.api.model.RegistrationRequests.CompleteOwnRegistration;
import zw.ac.uz.emhare.studentrecords.registration.api.model.RegistrationRequests.CreateOwnRegistration;
import zw.ac.uz.emhare.studentrecords.registration.api.model.RegistrationRequests.CreateRegistration;
import zw.ac.uz.emhare.studentrecords.registration.api.model.RegistrationRequests.RegistrationDecision;

/**
 * @author Tinashe K
 */
@RestController
@PermissionGroup(code = "STUDENT_RECORDS_REGISTRATIONS", name = "Registrations")
@RequestMapping("/api/student-records/registrations")
public class StudentRegistrationController {

  private static final String REGISTRATION_MANAGE =
      "@studentRecordsRbac.has(authentication, 'STUDENT_RECORDS_REGISTRATION_MANAGE')";
  private static final String REGISTRATION_ACADEMIC_REVIEW =
      "@studentRecordsRbac.has(authentication, 'STUDENT_RECORDS_REGISTRATION_ACADEMIC_REVIEW')";
  private static final String STUDENT = "hasAuthority('ROLE_student')";

  private final StudentRegistrationService registrationService;
  private final StudentOperationsRegister register;
  private final EmhareCurrentUserResolver currentUserResolver;
  private final CoreIdentityClient coreIdentityClient;

  public StudentRegistrationController(
      StudentRegistrationService registrationService,
      EmhareCurrentUserResolver currentUserResolver,
      CoreIdentityClient coreIdentityClient,
      StudentOperationsRegister register) {
    this.register = register;
    this.registrationService = registrationService;
    this.currentUserResolver = currentUserResolver;
    this.coreIdentityClient = coreIdentityClient;
  }

  @PreAuthorize(
      "hasAuthority('PERM_STUDENT_RECORDS_REGISTRATION_MANAGE') or"
          + " hasAuthority('PERM_STUDENT_RECORDS_REGISTRATION_ACADEMIC_REVIEW') or"
          + " hasAuthority('PERM_STUDENT_RECORDS_AMENDMENT_REQUEST')")
  @DeclaresPermissions({
    "STUDENT_RECORDS_REGISTRATION_MANAGE",
    "STUDENT_RECORDS_REGISTRATION_ACADEMIC_REVIEW",
    "STUDENT_RECORDS_AMENDMENT_REQUEST"
  })
  @GetMapping
  public StudentOperationsRegister.QueuePage<RegistrationSummary> list(
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "25") int size,
      @RequestParam Map<String, String> params) {
    return register.registrations(null, "ALL", page, size, params);
  }

  @PreAuthorize("hasAuthority('ROLE_student')")
  @SelfServiceEndpoint
  @GetMapping("/mine")
  public StudentOperationsRegister.OwnPage listMine(
      Authentication authentication,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "25") int size,
      @RequestParam Map<String, String> params) {
    return register.myRegistrations(
        registrationService.studentIdForUser(studentActor(authentication)), page, size, params);
  }

  @PreAuthorize("hasAuthority('ROLE_student')")
  @SelfServiceEndpoint
  @GetMapping("/mine/access")
  public RegistrationAccessSummary registrationAccessMine(
      Authentication authentication,
      @RequestParam UUID programmeEnrolmentId,
      @RequestParam UUID academicPeriodId,
      @RequestParam @jakarta.validation.constraints.Min(1) int programmePeriodNumber) {
    return registrationService.registrationAccessForUser(
        programmeEnrolmentId,
        academicPeriodId,
        programmePeriodNumber,
        studentActor(authentication));
  }

  @PreAuthorize("hasAuthority('ROLE_student')")
  @SelfServiceEndpoint
  @PostMapping("/mine")
  public ResponseEntity<RegistrationSummary> createMine(
      Authentication authentication, @Valid @RequestBody CreateOwnRegistration request) {
    RegistrationSummary created =
        registrationService.createForUser(request, studentActor(authentication));
    return ResponseEntity.created(URI.create("/api/student-records/registrations/" + created.id()))
        .body(created);
  }

  @PreAuthorize("hasAuthority('ROLE_student')")
  @SelfServiceEndpoint
  @PostMapping({"/mine/{registrationId}/complete", "/mine/{registrationId}/submit"})
  public RegistrationSummary completeMine(
      Authentication authentication,
      @PathVariable UUID registrationId,
      @Valid @RequestBody CompleteOwnRegistration request) {
    return registrationService.completeForUser(
        registrationId, request.expectedVersion(), studentActor(authentication));
  }

  @PreAuthorize("hasAuthority('ROLE_student')")
  @SelfServiceEndpoint
  @PostMapping("/mine/{registrationId}/refresh-financial-clearance")
  public RegistrationSummary refreshFinancialClearanceMine(
      Authentication authentication, @PathVariable UUID registrationId) {
    return registrationService.refreshFinancialClearanceForUser(
        registrationId, studentActor(authentication));
  }

  @RequiresPermission(
      value = "STUDENT_RECORDS_REGISTRATION_MANAGE",
      name = "Student records registration manage",
      risk = PermissionRisk.ELEVATED)
  @PostMapping
  public ResponseEntity<RegistrationSummary> create(
      Authentication authentication, @Valid @RequestBody CreateRegistration request) {
    RegistrationSummary created = registrationService.create(request, actor(authentication));
    return ResponseEntity.created(URI.create("/api/student-records/registrations/" + created.id()))
        .body(created);
  }

  @RequiresPermission(
      value = "STUDENT_RECORDS_REGISTRATION_MANAGE",
      name = "Student records registration manage",
      risk = PermissionRisk.ELEVATED)
  @PostMapping({"/{registrationId}/complete", "/{registrationId}/submit"})
  public RegistrationSummary complete(
      Authentication authentication,
      @PathVariable UUID registrationId,
      @Valid @RequestBody RegistrationRequests.CompleteRegistration request) {
    return registrationService.complete(
        registrationId,
        request.expectedVersion(),
        AuditDescription.routine(request.reason(), "Student registration completed."),
        actor(authentication));
  }

  @RequiresPermission(
      value = "STUDENT_RECORDS_REGISTRATION_MANAGE",
      name = "Student records registration manage",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/{registrationId}/refresh-financial-clearance")
  public RegistrationSummary refreshFinancialClearance(@PathVariable UUID registrationId) {
    return registrationService.refreshFinancialClearance(registrationId);
  }

  @RequiresPermission(
      value = "STUDENT_RECORDS_REGISTRATION_ACADEMIC_REVIEW",
      name = "Student records registration academic review",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/{registrationId}/academic-approve")
  public RegistrationSummary approveAcademically(
      Authentication authentication,
      @PathVariable UUID registrationId,
      @Valid @RequestBody RegistrationDecision request) {
    throw new ResponseStatusException(
        HttpStatus.GONE,
        "Separate academic approval is retired. Complete registration to validate and confirm it"
            + " automatically.");
  }

  @RequiresPermission(
      value = "STUDENT_RECORDS_REGISTRATION_MANAGE",
      name = "Student records registration manage",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/{registrationId}/confirm")
  public RegistrationSummary confirm(
      Authentication authentication,
      @PathVariable UUID registrationId,
      @Valid @RequestBody RegistrationDecision request) {
    throw new ResponseStatusException(
        HttpStatus.GONE,
        "Separate Registry confirmation is retired. Use the registration completion action.");
  }

  @PreAuthorize(
      "hasAuthority('PERM_STUDENT_RECORDS_REGISTRATION_MANAGE') or"
          + " hasAuthority('PERM_STUDENT_RECORDS_REGISTRATION_ACADEMIC_REVIEW')")
  @DeclaresPermissions({
    "STUDENT_RECORDS_REGISTRATION_MANAGE",
    "STUDENT_RECORDS_REGISTRATION_ACADEMIC_REVIEW"
  })
  @PostMapping("/{registrationId}/reject")
  public RegistrationSummary reject(
      Authentication authentication,
      @PathVariable UUID registrationId,
      @Valid @RequestBody RegistrationDecision request) {
    return registrationService.reject(
        registrationId, request.expectedVersion(), request.reason(), actor(authentication));
  }

  private UUID actor(Authentication authentication) {
    return currentUserResolver
        .fromAuthentication(authentication)
        .orElseThrow(() -> new IllegalStateException("Authenticated user is required."))
        .auditUserId();
  }

  private UUID studentActor(Authentication authentication) {
    return coreIdentityClient.syncCurrentUserId(authentication);
  }
}
