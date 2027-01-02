package zw.ac.uz.emhare.assessmentresults.assessment.api.controller;

import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import zw.ac.uz.emhare.assessmentresults.assessment.*;
import zw.ac.uz.emhare.assessmentresults.assessment.api.model.*;
import zw.ac.uz.emhare.assessmentresults.assessment.api.model.AssessmentRequests.*;
import zw.ac.uz.emhare.assessmentresults.assessment.api.model.AssessmentResponses.*;
import zw.ac.uz.emhare.common.persistence.CampusRegister;
import zw.ac.uz.emhare.common.security.EmhareCurrentUser;
import zw.ac.uz.emhare.common.security.EmhareCurrentUserResolver;
import zw.ac.uz.emhare.common.security.RegistrationNumberLookup;
import zw.ac.uz.emhare.common.security.permission.PermissionGroup;
import zw.ac.uz.emhare.common.security.permission.PermissionRisk;
import zw.ac.uz.emhare.common.security.permission.RequiresPermission;

/**
 * @author Tinashe K
 */
@RestController
@PermissionGroup(code = "ASSESSMENT_RESULTS_OPERATIONS", name = "Assessment operations")
@RequestMapping("/api/assessment-results")
public class AssessmentOperationsController {
  private static final String ACADEMIC_OPERATIONS =
      "hasAnyAuthority('ROLE_system-admin', 'ROLE_academic-admin')";
  private final AssessmentCalculationJobs jobs;
  private final GovernedAssessmentService service;
  private final EmhareCurrentUserResolver currentUserResolver;

  public AssessmentOperationsController(
      GovernedAssessmentService service,
      AssessmentCalculationJobs jobs,
      EmhareCurrentUserResolver currentUserResolver) {
    this.service = service;
    this.jobs = jobs;
    this.currentUserResolver = currentUserResolver;
  }

  @RequiresPermission(
      value = "ASSESSMENT_RESULTS_OFFERING_CREATE",
      name = "Create offering",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/offerings")
  public ResponseEntity<OfferingSummary> createOffering(
      @Valid @RequestBody CreateOffering request) {
    OfferingSummary created = service.createOffering(request);
    return ResponseEntity.created(URI.create("/api/assessment-results/offerings/" + created.id()))
        .body(created);
  }

  @RequiresPermission(
      value = "ASSESSMENT_RESULTS_SCHEME_CREATE",
      name = "Create scheme",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/offerings/{offeringId}/schemes")
  public ResponseEntity<SchemeSummary> createScheme(
      @PathVariable UUID offeringId, @Valid @RequestBody CreateScheme request) {
    SchemeSummary created = service.createScheme(offeringId, request);
    return ResponseEntity.created(URI.create("/api/assessment-results/schemes/" + created.id()))
        .body(created);
  }

  @RequiresPermission(
      value = "ASSESSMENT_RESULTS_SCHEME_APPROVE",
      name = "Approve scheme",
      risk = PermissionRisk.CRITICAL)
  @PostMapping("/schemes/{schemeId}/approve")
  public SchemeSummary approveScheme(
      Authentication authentication,
      @PathVariable UUID schemeId,
      @Valid @RequestBody Decision request) {
    return service.approveScheme(schemeId, request, actor(authentication));
  }

  @RequiresPermission(
      value = "ASSESSMENT_RESULTS_MARK_CAPTURE",
      name = "Capture mark",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/components/{componentId}/marks")
  public List<MarkSummary> captureMarks(
      Authentication authentication,
      @PathVariable UUID componentId,
      @Valid @RequestBody CaptureMarkBatch request) {
    EmhareCurrentUser user = user(authentication);
    return service.captureMarks(
        componentId, request, user.auditUserId(), user.hasRealmRole("system-admin"));
  }

  @RequiresPermission(
      value = "ASSESSMENT_RESULTS_MARK_SUBMIT",
      name = "Submit mark",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/marks/{markId}/submit")
  public MarkSummary submitMark(
      Authentication authentication,
      @PathVariable UUID markId,
      @RequestParam long expectedVersion) {
    EmhareCurrentUser user = user(authentication);
    return service.submitMark(
        markId, expectedVersion, user.auditUserId(), user.hasRealmRole("system-admin"));
  }

  @RequiresPermission(
      value = "ASSESSMENT_RESULTS_AMENDMENT_REQUEST",
      name = "Request amendment",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/marks/{markId}/amendments")
  public AmendmentSummary requestAmendment(
      Authentication authentication,
      @PathVariable UUID markId,
      @Valid @RequestBody RequestAmendment request) {
    EmhareCurrentUser user = user(authentication);
    return service.requestAmendment(
        markId, request, user.auditUserId(), user.hasRealmRole("system-admin"));
  }

  @RequiresPermission(
      value = "ASSESSMENT_RESULTS_AMENDMENT_APPROVE",
      name = "Approve amendment",
      risk = PermissionRisk.CRITICAL)
  @PostMapping("/amendments/{amendmentId}/approve")
  public AmendmentSummary approveAmendment(
      Authentication authentication,
      @PathVariable UUID amendmentId,
      @Valid @RequestBody Decision request) {
    return service.approveAmendment(amendmentId, request, actor(authentication));
  }

  @RequiresPermission(
      value = "ASSESSMENT_RESULTS_AMENDMENT_REJECT",
      name = "Reject amendment",
      risk = PermissionRisk.CRITICAL)
  @PostMapping("/amendments/{amendmentId}/reject")
  public AmendmentSummary rejectAmendment(
      Authentication authentication,
      @PathVariable UUID amendmentId,
      @Valid @RequestBody Decision request) {
    return service.rejectAmendment(amendmentId, request, actor(authentication));
  }

  @RequiresPermission(
      value = "ASSESSMENT_RESULTS_OPERATION_CALCULATE",
      name = "Calculate assessment operation",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/offerings/{offeringId}/calculations")
  public ResponseEntity<Map<String, String>> refreshBeforeCalculating() {
    return ResponseEntity.status(409)
        .body(Map.of("message", "Refresh the portal before starting a background calculation."));
  }

  @RequiresPermission(
      value = "ASSESSMENT_RESULTS_OPERATION_CALCULATE",
      name = "Calculate assessment operation",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/offerings/{offeringId}/calculation-jobs")
  public ResponseEntity<CalculationRunSummary> calculate(
      Authentication authentication, @PathVariable UUID offeringId) {
    return ResponseEntity.accepted().body(jobs.enqueue(offeringId, actor(authentication)));
  }

  @RequiresPermission(value = "ASSESSMENT_RESULTS_CALCULATION_READ", name = "View calculation")
  @GetMapping("/calculation-jobs")
  public CampusRegister.Page calculations(
      Authentication authentication, @RequestParam Map<String, String> params) {
    return jobs.history(actor(authentication), params);
  }

  @RequiresPermission(value = "ASSESSMENT_RESULTS_CALCULATION_READ", name = "View calculation")
  @GetMapping("/calculation-jobs/history")
  public ResponseEntity<AssessmentCalculationJobs.TaskPage> calculationHistory(
      Authentication authentication,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "10") int size,
      @RequestParam(defaultValue = "") String search) {
    return ResponseEntity.ok()
        .cacheControl(CacheControl.noStore())
        .body(jobs.taskHistory(actor(authentication), page, size, search));
  }

  @RequiresPermission(value = "ASSESSMENT_RESULTS_CALCULATION_READ", name = "View calculation")
  @GetMapping("/calculation-jobs/{runId}")
  public CalculationRunSummary calculation(
      Authentication authentication, @PathVariable UUID runId) {
    return jobs.details(runId, actor(authentication));
  }

  @RequiresPermission(value = "ASSESSMENT_RESULTS_CALCULATION_READ", name = "View calculation")
  @GetMapping("/calculation-jobs/{runId}/outcomes")
  @RegistrationNumberLookup
  public CampusRegister.Page outcomes(
      Authentication authentication,
      @PathVariable UUID runId,
      @RequestParam Map<String, String> params) {
    return jobs.outcomes(runId, actor(authentication), params);
  }

  private UUID actor(Authentication authentication) {
    return user(authentication).auditUserId();
  }

  private EmhareCurrentUser user(Authentication authentication) {
    return currentUserResolver
        .fromAuthentication(authentication)
        .orElseThrow(() -> new IllegalStateException("Authenticated user is required."));
  }
}
