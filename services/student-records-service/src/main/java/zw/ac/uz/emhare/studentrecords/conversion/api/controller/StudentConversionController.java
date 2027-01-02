package zw.ac.uz.emhare.studentrecords.conversion.api.controller;

import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import zw.ac.uz.emhare.common.security.EmhareCurrentUserResolver;
import zw.ac.uz.emhare.common.security.RegistrationNumberLookup;
import zw.ac.uz.emhare.common.security.permission.DeclaresPermissions;
import zw.ac.uz.emhare.common.security.permission.PermissionGroup;
import zw.ac.uz.emhare.common.security.permission.PermissionRisk;
import zw.ac.uz.emhare.common.security.permission.RequiresPermission;
import zw.ac.uz.emhare.studentrecords.conversion.*;
import zw.ac.uz.emhare.studentrecords.conversion.StudentConversionService;
import zw.ac.uz.emhare.studentrecords.conversion.StudentConversionSummary;
import zw.ac.uz.emhare.studentrecords.conversion.api.model.*;

/**
 * @author Tinashe K
 */
@RestController
@PermissionGroup(code = "STUDENT_RECORDS_CONVERSIONS", name = "Student conversions")
@RequestMapping("/api/student-records/conversions")
public class StudentConversionController {
  private final ReturningStudentReviewService returningStudents;
  private final StudentConversionService conversionService;
  private final EmhareCurrentUserResolver currentUserResolver;

  public StudentConversionController(
      StudentConversionService conversionService,
      EmhareCurrentUserResolver currentUserResolver,
      ReturningStudentReviewService returningStudents) {
    this.returningStudents = returningStudents;
    this.conversionService = conversionService;
    this.currentUserResolver = currentUserResolver;
  }

  public record Match(
      @jakarta.validation.constraints.NotBlank String permanentNumber,
      @jakarta.validation.constraints.Size(min = 10, max = 1000) String evidence) {}

  @PreAuthorize(
      "hasAuthority('PERM_STUDENT_RECORDS_REGISTRATION_MANAGE') or"
          + " hasAuthority('PERM_STUDENT_RECORDS_REGISTRATION_OVERRIDE_REQUEST')")
  @DeclaresPermissions({
    "STUDENT_RECORDS_REGISTRATION_MANAGE",
    "STUDENT_RECORDS_REGISTRATION_OVERRIDE_REQUEST"
  })
  @GetMapping("/lookups/studentEnrolments")
  @RegistrationNumberLookup
  public StudentConversionService.EnrolmentPage studentEnrolments(
      @RequestParam(defaultValue = "") String search,
      @RequestParam(required = false) List<UUID> ids,
      @RequestParam(defaultValue = "false") boolean activeStudent,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "25") int size) {
    return conversionService.studentEnrolments(search, ids, activeStudent, page, size);
  }

  @RequiresPermission(
      value = "STUDENT_RECORDS_CONVERSION_MANAGE",
      name = "Student records conversion manage",
      risk = PermissionRisk.ELEVATED)
  @GetMapping("/identity-reviews")
  @RegistrationNumberLookup
  public ReturningStudentReviewService.ReviewPage pendingIdentityReviews(
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "25") int size,
      @RequestParam java.util.Map<String, String> params) {
    return returningStudents.pending(page, size, params);
  }

  @RequiresPermission(
      value = "STUDENT_RECORDS_CONVERSION_MANAGE",
      name = "Student records conversion manage",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/identity-reviews/{id}/verify")
  @RegistrationNumberLookup(verification = true)
  public ReturningStudentReviewService.View verifyReturningStudent(
      @PathVariable UUID id, Authentication authentication, @Valid @RequestBody Match match) {
    UUID actor = currentUserResolver.fromAuthentication(authentication).orElseThrow().auditUserId();
    return returningStudents.verify(id, match.permanentNumber(), match.evidence(), actor);
  }

  @RequiresPermission(
      value = "STUDENT_RECORDS_CONVERSION_MANAGE",
      name = "Student records conversion manage",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/{conversionRequestId}/retry")
  public StudentConversionSummary retryConversion(
      Authentication authentication,
      @PathVariable UUID conversionRequestId,
      @Valid @RequestBody RetryStudentConversionRequest request) {
    UUID actorUserId =
        currentUserResolver
            .fromAuthentication(authentication)
            .orElseThrow(() -> new IllegalStateException("Authenticated user is required."))
            .auditUserId();
    return conversionService.retryProvisioning(conversionRequestId, request.reason(), actorUserId);
  }
}
