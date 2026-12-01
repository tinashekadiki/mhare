package zw.ac.uz.emhare.studentrecords.registration.api.controller;

import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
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
import zw.ac.uz.emhare.common.security.EmhareCurrentUserResolver;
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
@RequestMapping("/api/student-records/registrations")
public class StudentRegistrationController {

  private static final String REGISTRATION_MANAGE =
      "@studentRecordsRbac.has(authentication, 'STUDENT_RECORDS_REGISTRATION_MANAGE')";
  private static final String REGISTRATION_ACADEMIC_REVIEW =
      "@studentRecordsRbac.has(authentication, 'STUDENT_RECORDS_REGISTRATION_ACADEMIC_REVIEW')";
  private static final String STUDENT = "hasAuthority('ROLE_student')";

  private final StudentRegistrationService registrationService;
  private final EmhareCurrentUserResolver currentUserResolver;
  private final CoreIdentityClient coreIdentityClient;

  public StudentRegistrationController(
      StudentRegistrationService registrationService,
      EmhareCurrentUserResolver currentUserResolver,
      CoreIdentityClient coreIdentityClient) {
    this.registrationService = registrationService;
    this.currentUserResolver = currentUserResolver;
    this.coreIdentityClient = coreIdentityClient;
  }

  @GetMapping
  @PreAuthorize(
      REGISTRATION_MANAGE
          + " or "
          + REGISTRATION_ACADEMIC_REVIEW
          + " or @studentRecordsRbac.has(authentication, 'STUDENT_RECORDS_AMENDMENT_REQUEST')")
  public List<RegistrationSummary> list() {
    return registrationService.list();
  }

  @GetMapping("/mine")
  @PreAuthorize(STUDENT)
  public List<RegistrationSummary> listMine(Authentication authentication) {
    return registrationService.listForUser(studentActor(authentication));
  }

  @GetMapping("/mine/access")
  @PreAuthorize(STUDENT)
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

  @PostMapping("/mine")
  @PreAuthorize(STUDENT)
  public ResponseEntity<RegistrationSummary> createMine(
      Authentication authentication, @Valid @RequestBody CreateOwnRegistration request) {
    RegistrationSummary created =
        registrationService.createForUser(request, studentActor(authentication));
    return ResponseEntity.created(URI.create("/api/student-records/registrations/" + created.id()))
        .body(created);
  }

  @PostMapping({"/mine/{registrationId}/complete", "/mine/{registrationId}/submit"})
  @PreAuthorize(STUDENT)
  public RegistrationSummary completeMine(
      Authentication authentication,
      @PathVariable UUID registrationId,
      @Valid @RequestBody CompleteOwnRegistration request) {
    return registrationService.completeForUser(
        registrationId, request.expectedVersion(), studentActor(authentication));
  }

  @PostMapping("/mine/{registrationId}/refresh-financial-clearance")
  @PreAuthorize(STUDENT)
  public RegistrationSummary refreshFinancialClearanceMine(
      Authentication authentication, @PathVariable UUID registrationId) {
    return registrationService.refreshFinancialClearanceForUser(
        registrationId, studentActor(authentication));
  }

  @PostMapping
  @PreAuthorize(REGISTRATION_MANAGE)
  public ResponseEntity<RegistrationSummary> create(
      Authentication authentication, @Valid @RequestBody CreateRegistration request) {
    RegistrationSummary created = registrationService.create(request, actor(authentication));
    return ResponseEntity.created(URI.create("/api/student-records/registrations/" + created.id()))
        .body(created);
  }

  @PostMapping({"/{registrationId}/complete", "/{registrationId}/submit"})
  @PreAuthorize(REGISTRATION_MANAGE)
  public RegistrationSummary complete(
      Authentication authentication,
      @PathVariable UUID registrationId,
      @Valid @RequestBody RegistrationDecision request) {
    return registrationService.complete(
        registrationId, request.expectedVersion(), request.reason(), actor(authentication));
  }

  @PostMapping("/{registrationId}/refresh-financial-clearance")
  @PreAuthorize(REGISTRATION_MANAGE)
  public RegistrationSummary refreshFinancialClearance(@PathVariable UUID registrationId) {
    return registrationService.refreshFinancialClearance(registrationId);
  }

  @PostMapping("/{registrationId}/academic-approve")
  @PreAuthorize(REGISTRATION_ACADEMIC_REVIEW)
  public RegistrationSummary approveAcademically(
      Authentication authentication,
      @PathVariable UUID registrationId,
      @Valid @RequestBody RegistrationDecision request) {
    throw new ResponseStatusException(
        HttpStatus.GONE,
        "Separate academic approval is retired. Complete registration to validate and confirm it automatically.");
  }

  @PostMapping("/{registrationId}/confirm")
  @PreAuthorize(REGISTRATION_MANAGE)
  public RegistrationSummary confirm(
      Authentication authentication,
      @PathVariable UUID registrationId,
      @Valid @RequestBody RegistrationDecision request) {
    throw new ResponseStatusException(
        HttpStatus.GONE,
        "Separate Registry confirmation is retired. Use the registration completion action.");
  }

  @PostMapping("/{registrationId}/reject")
  @PreAuthorize(REGISTRATION_MANAGE + " or " + REGISTRATION_ACADEMIC_REVIEW)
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
