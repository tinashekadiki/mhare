package zw.ac.uz.emhare.studentrecords.registration.amendment.api.controller;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import zw.ac.uz.emhare.common.security.EmhareCurrentUserResolver;
import zw.ac.uz.emhare.common.security.RegistrationNumberLookup;
import zw.ac.uz.emhare.common.security.permission.DeclaresPermissions;
import zw.ac.uz.emhare.common.security.permission.PermissionGroup;
import zw.ac.uz.emhare.common.security.permission.PermissionRisk;
import zw.ac.uz.emhare.common.security.permission.RequiresPermission;
import zw.ac.uz.emhare.studentrecords.registration.amendment.*;

/**
 * @author Tinashe K
 */
@RestController
@PermissionGroup(code = "STUDENT_RECORDS_REGISTRATION_AMENDMENTS", name = "Registration amendments")
@RequestMapping("/api/student-records/registration-amendments")
public class RegistrationAmendmentController {
  private final RegistrationAmendmentService service;
  private final EmhareCurrentUserResolver resolver;

  public RegistrationAmendmentController(
      RegistrationAmendmentService service, EmhareCurrentUserResolver resolver) {
    this.service = service;
    this.resolver = resolver;
  }

  @PreAuthorize(
      "hasAuthority('PERM_STUDENT_RECORDS_AMENDMENT_REQUEST') or"
          + " hasAuthority('PERM_STUDENT_RECORDS_AMENDMENT_APPROVE')")
  @DeclaresPermissions({"STUDENT_RECORDS_AMENDMENT_REQUEST", "STUDENT_RECORDS_AMENDMENT_APPROVE"})
  @GetMapping
  @RegistrationNumberLookup
  public Page<RegistrationAmendmentSummary> list(
      @RequestParam(defaultValue = "0") @Min(0) int page,
      @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size,
      @RequestParam java.util.Map<String, String> params) {
    return service.list(page, size, params);
  }

  @RequiresPermission(
      value = "STUDENT_RECORDS_AMENDMENT_REQUEST",
      name = "Student records amendment request",
      risk = PermissionRisk.ELEVATED)
  @PostMapping
  public RegistrationAmendmentSummary request(
      Authentication authentication, @Valid @RequestBody Request request) {
    return service.request(
        request.registrationSessionId(),
        request.proposedCurriculumModuleIds(),
        request.reason(),
        actor(authentication));
  }

  @RequiresPermission(
      value = "STUDENT_RECORDS_AMENDMENT_APPROVE",
      name = "Student records amendment approve",
      risk = PermissionRisk.CRITICAL)
  @PostMapping("/{id}/decision")
  public RegistrationAmendmentSummary decide(
      Authentication authentication, @PathVariable UUID id, @Valid @RequestBody Decision request) {
    return service.decide(id, request.approve(), request.reason(), actor(authentication));
  }

  private UUID actor(Authentication authentication) {
    return resolver
        .fromAuthentication(authentication)
        .orElseThrow(() -> new IllegalStateException("Authenticated user is required."))
        .auditUserId();
  }

  public record Request(
      @NotNull UUID registrationSessionId,
      @NotEmpty Set<UUID> proposedCurriculumModuleIds,
      @NotBlank @Size(min = 10, max = 1000) String reason) {}

  public record Decision(boolean approve, @NotBlank @Size(max = 1000) String reason) {}
}
