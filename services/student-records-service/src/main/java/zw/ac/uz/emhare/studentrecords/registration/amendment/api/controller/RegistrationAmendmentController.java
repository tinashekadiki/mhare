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
import zw.ac.uz.emhare.studentrecords.registration.amendment.*;

/**
 * @author Tinashe K
 */
@RestController
@RequestMapping("/api/student-records/registration-amendments")
public class RegistrationAmendmentController {
  private final RegistrationAmendmentService service;
  private final EmhareCurrentUserResolver resolver;

  public RegistrationAmendmentController(
      RegistrationAmendmentService service, EmhareCurrentUserResolver resolver) {
    this.service = service;
    this.resolver = resolver;
  }

  @GetMapping
  @PreAuthorize(
      "@studentRecordsRbac.has(authentication, 'STUDENT_RECORDS_AMENDMENT_REQUEST') or @studentRecordsRbac.has(authentication, 'STUDENT_RECORDS_AMENDMENT_APPROVE')")
  public Page<RegistrationAmendmentSummary> list(
      @RequestParam(defaultValue = "0") @Min(0) int page,
      @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
    return service.list(page, size);
  }

  @PostMapping
  @PreAuthorize("@studentRecordsRbac.has(authentication, 'STUDENT_RECORDS_AMENDMENT_REQUEST')")
  public RegistrationAmendmentSummary request(
      Authentication authentication, @Valid @RequestBody Request request) {
    return service.request(
        request.registrationSessionId(),
        request.proposedCurriculumModuleIds(),
        request.reason(),
        actor(authentication));
  }

  @PostMapping("/{id}/decision")
  @PreAuthorize("@studentRecordsRbac.has(authentication, 'STUDENT_RECORDS_AMENDMENT_APPROVE')")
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
