package zw.ac.uz.emhare.studentrecords.transfer.api.controller;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import zw.ac.uz.emhare.common.security.EmhareCurrentUserResolver;
import zw.ac.uz.emhare.studentrecords.transfer.*;
import zw.ac.uz.emhare.studentrecords.transfer.domain.model.ProgrammeTransferDecision;
import zw.ac.uz.emhare.studentrecords.transfer.domain.model.ProgrammeTransferRequest;

/**
 * @author Tinashe K
 */
@RestController
@RequestMapping("/api/student-records/programme-transfers")
public class ProgrammeTransferController {
  private final ProgrammeTransferService service;
  private final EmhareCurrentUserResolver currentUserResolver;

  public ProgrammeTransferController(
      ProgrammeTransferService service, EmhareCurrentUserResolver currentUserResolver) {
    this.service = service;
    this.currentUserResolver = currentUserResolver;
  }

  @GetMapping
  @PreAuthorize("@studentRecordsRbac.has(authentication, 'STUDENT_RECORDS_TRANSFER_READ')")
  public Page<ProgrammeTransferSummary> list(
      @RequestParam(defaultValue = "0") @Min(0) int page,
      @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
    return service.list(page, size);
  }

  @GetMapping("/eligible-enrolments")
  @PreAuthorize("@studentRecordsRbac.has(authentication, 'STUDENT_RECORDS_TRANSFER_REQUEST')")
  public java.util.List<ProgrammeTransferService.EligibleEnrolment> eligibleEnrolments() {
    return service.eligibleEnrolments();
  }

  @PostMapping
  @PreAuthorize("@studentRecordsRbac.has(authentication, 'STUDENT_RECORDS_TRANSFER_REQUEST')")
  public ProgrammeTransferSummary request(
      Authentication authentication, @Valid @RequestBody Request body) {
    return service.request(
        new ProgrammeTransferService.Request(
            body.studentId(),
            body.sourceEnrolmentId(),
            body.targetProgrammeId(),
            body.targetProgrammeVersionId(),
            body.transferKind(),
            body.requestedSpecialisation(),
            body.effectiveDate(),
            body.equivalenceEvidence(),
            body.reason()),
        actor(authentication));
  }

  @PostMapping("/{id}/department-decision")
  @PreAuthorize(
      "@studentRecordsRbac.has(authentication, 'STUDENT_RECORDS_TRANSFER_DEPARTMENT_DECIDE')")
  public ProgrammeTransferSummary decideDepartment(
      Authentication authentication,
      @PathVariable UUID id,
      @Valid @RequestBody StagedDecision body) {
    if (body.stage() != ProgrammeTransferDecision.Stage.CURRENT_DEPARTMENT_REVIEW
        && body.stage() != ProgrammeTransferDecision.Stage.TARGET_DEPARTMENT_REVIEW) {
      throw new IllegalArgumentException(
          "A department decision requires a department review stage.");
    }
    return decide(authentication, id, body.stage(), body.approve(), body.reason(), body.evidence());
  }

  @PostMapping("/{id}/faculty-decision")
  @PreAuthorize(
      "@studentRecordsRbac.has(authentication, 'STUDENT_RECORDS_TRANSFER_FACULTY_DECIDE')")
  public ProgrammeTransferSummary decideFaculty(
      Authentication authentication,
      @PathVariable UUID id,
      @Valid @RequestBody StagedDecision body) {
    if (body.stage() != ProgrammeTransferDecision.Stage.CURRENT_FACULTY_APPROVAL
        && body.stage() != ProgrammeTransferDecision.Stage.TARGET_FACULTY_APPROVAL) {
      throw new IllegalArgumentException("A faculty decision requires a faculty approval stage.");
    }
    return decide(authentication, id, body.stage(), body.approve(), body.reason(), body.evidence());
  }

  @PostMapping("/{id}/credit-evaluation")
  @PreAuthorize(
      "@studentRecordsRbac.has(authentication, 'STUDENT_RECORDS_TRANSFER_CREDIT_EVALUATE')")
  public ProgrammeTransferSummary evaluateCredits(
      Authentication authentication, @PathVariable UUID id, @Valid @RequestBody Decision body) {
    return decide(
        authentication,
        id,
        ProgrammeTransferDecision.Stage.REGISTRY_CREDIT_EVALUATION,
        body.approve(),
        body.reason(),
        body.evidence());
  }

  @PostMapping("/{id}/final-decision")
  @PreAuthorize("@studentRecordsRbac.has(authentication, 'STUDENT_RECORDS_TRANSFER_EXECUTE')")
  public ProgrammeTransferSummary decideFinally(
      Authentication authentication, @PathVariable UUID id, @Valid @RequestBody Decision body) {
    return decide(
        authentication,
        id,
        ProgrammeTransferDecision.Stage.REGISTRY_FINAL_APPROVAL,
        body.approve(),
        body.reason(),
        body.evidence());
  }

  private ProgrammeTransferSummary decide(
      Authentication authentication,
      UUID id,
      ProgrammeTransferDecision.Stage stage,
      boolean approve,
      String reason,
      Map<String, Object> evidence) {
    return service.decide(
        id,
        stage,
        new ProgrammeTransferService.Decision(approve, reason, evidence),
        actor(authentication));
  }

  private UUID actor(Authentication authentication) {
    return currentUserResolver
        .fromAuthentication(authentication)
        .orElseThrow(() -> new IllegalStateException("Authenticated user is required."))
        .auditUserId();
  }

  public record Request(
      @NotNull UUID studentId,
      @NotNull UUID sourceEnrolmentId,
      @NotNull UUID targetProgrammeId,
      @NotNull UUID targetProgrammeVersionId,
      @NotNull ProgrammeTransferRequest.Kind transferKind,
      String requestedSpecialisation,
      @NotNull LocalDate effectiveDate,
      Map<String, Object> equivalenceEvidence,
      @NotBlank @Size(min = 10, max = 1000) String reason) {}

  public record StagedDecision(
      @NotNull ProgrammeTransferDecision.Stage stage,
      boolean approve,
      @NotBlank @Size(max = 1000) String reason,
      Map<String, Object> evidence) {}

  public record Decision(
      boolean approve, @NotBlank @Size(max = 1000) String reason, Map<String, Object> evidence) {}
}
