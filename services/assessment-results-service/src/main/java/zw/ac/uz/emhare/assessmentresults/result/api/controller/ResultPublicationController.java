package zw.ac.uz.emhare.assessmentresults.result.api.controller;

import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import zw.ac.uz.emhare.assessmentresults.result.*;
import zw.ac.uz.emhare.assessmentresults.result.api.model.*;
import zw.ac.uz.emhare.assessmentresults.result.api.model.ResultRequests.CreateGradingScheme;
import zw.ac.uz.emhare.assessmentresults.result.api.model.ResultRequests.CreateResultBatch;
import zw.ac.uz.emhare.assessmentresults.result.api.model.ResultRequests.Decision;
import zw.ac.uz.emhare.assessmentresults.result.api.model.ResultRequests.RequestPublishedResultAmendment;
import zw.ac.uz.emhare.assessmentresults.result.api.model.ResultResponses.BatchSummary;
import zw.ac.uz.emhare.assessmentresults.result.api.model.ResultResponses.CorrectionSourceSummary;
import zw.ac.uz.emhare.assessmentresults.result.api.model.ResultResponses.GradingSummary;
import zw.ac.uz.emhare.assessmentresults.result.api.model.ResultResponses.PublishedResultAmendmentPage;
import zw.ac.uz.emhare.assessmentresults.result.api.model.ResultResponses.PublishedResultAmendmentSummary;
import zw.ac.uz.emhare.assessmentresults.result.api.model.ResultResponses.PublishedResultPage;
import zw.ac.uz.emhare.common.security.EmhareCurrentUserResolver;
import zw.ac.uz.emhare.common.security.permission.PermissionGroup;
import zw.ac.uz.emhare.common.security.permission.PermissionRisk;
import zw.ac.uz.emhare.common.security.permission.RequiresPermission;

/**
 * @author Tinashe K
 */
@RestController
@PermissionGroup(code = "ASSESSMENT_RESULTS_PUBLICATION", name = "Result publication")
@RequestMapping("/api/results")
public class ResultPublicationController {

  private final ResultPublicationService resultPublicationService;
  private final EmhareCurrentUserResolver currentUserResolver;

  public ResultPublicationController(
      ResultPublicationService resultPublicationService,
      EmhareCurrentUserResolver currentUserResolver) {
    this.resultPublicationService = resultPublicationService;
    this.currentUserResolver = currentUserResolver;
  }

  @RequiresPermission(value = "ASSESSMENT_RESULTS_GRADING_READ", name = "View grading")
  @GetMapping("/grading-schemes")
  public List<GradingSummary> grading() {
    return resultPublicationService.grading();
  }

  @RequiresPermission(
      value = "ASSESSMENT_RESULTS_GRADING_CREATE",
      name = "Create grading",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/grading-schemes")
  public GradingSummary createGrading(@Valid @RequestBody CreateGradingScheme request) {
    return resultPublicationService.createGrading(request);
  }

  @RequiresPermission(
      value = "ASSESSMENT_RESULTS_GRADING_APPROVE",
      name = "Approve grading",
      risk = PermissionRisk.CRITICAL)
  @PostMapping("/grading-schemes/{id}/approve")
  public GradingSummary approveGrading(
      Authentication authentication, @PathVariable UUID id, @Valid @RequestBody Decision request) {
    return resultPublicationService.approveGrading(id, request, actor(authentication));
  }

  @RequiresPermission(value = "ASSESSMENT_RESULTS_BATCH_READ", name = "View batch")
  @GetMapping("/batches")
  public List<BatchSummary> batches() {
    return resultPublicationService.batches();
  }

  @RequiresPermission(
      value = "ASSESSMENT_RESULTS_BATCH_CREATE",
      name = "Create batch",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/batches")
  public BatchSummary createBatch(
      Authentication authentication, @Valid @RequestBody CreateResultBatch request) {
    return resultPublicationService.createBatch(request, actor(authentication));
  }

  @RequiresPermission(
      value = "ASSESSMENT_RESULTS_BATCH_DECIDE",
      name = "Decide on batch",
      risk = PermissionRisk.CRITICAL)
  @PostMapping("/batches/{id}/{action:submit|moderate|approve|publish}")
  public BatchSummary moveBatch(
      Authentication authentication,
      @PathVariable UUID id,
      @PathVariable String action,
      @Valid @RequestBody Decision request) {
    return resultPublicationService.moveBatch(id, action, request, actor(authentication));
  }

  @RequiresPermission(
      value = "ASSESSMENT_RESULTS_PUBLISHED_RESULT_READ",
      name = "View published result")
  @GetMapping("/published-results")
  public PublishedResultPage publishedResults(
      @RequestParam(defaultValue = "") String studentNumber,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "25") int size,
      @RequestParam(required = false) UUID academicPeriodId,
      @RequestParam Map<String, String> parameters) {
    return resultPublicationService.publishedResults(
        studentNumber, academicPeriodId, page, size, parameters);
  }

  @RequiresPermission(
      value = "ASSESSMENT_RESULTS_CORRECTION_SOURCE_READ",
      name = "View correction source")
  @GetMapping("/published-results/{id}/correction-sources")
  public List<CorrectionSourceSummary> correctionSources(@PathVariable UUID id) {
    return resultPublicationService.correctionSources(id);
  }

  @RequiresPermission(value = "ASSESSMENT_RESULTS_AMENDMENT_READ", name = "View amendment")
  @GetMapping("/published-result-amendments")
  public PublishedResultAmendmentPage amendments(
      @RequestParam(required = false) UUID academicPeriodId,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "25") int size,
      @RequestParam Map<String, String> parameters) {
    return resultPublicationService.amendments(academicPeriodId, page, size, parameters);
  }

  @RequiresPermission(
      value = "ASSESSMENT_RESULTS_AMENDMENT_REQUEST",
      name = "Request amendment",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/published-result-amendments")
  public PublishedResultAmendmentSummary requestAmendment(
      Authentication authentication, @Valid @RequestBody RequestPublishedResultAmendment request) {
    return resultPublicationService.requestAmendment(request, actor(authentication));
  }

  @RequiresPermission(
      value = "ASSESSMENT_RESULTS_AMENDMENT_DECIDE",
      name = "Decide on amendment",
      risk = PermissionRisk.CRITICAL)
  @PostMapping("/published-result-amendments/{id}/{action:review|approve|apply|reject}")
  public PublishedResultAmendmentSummary moveAmendment(
      Authentication authentication,
      @PathVariable UUID id,
      @PathVariable String action,
      @Valid @RequestBody Decision request) {
    return resultPublicationService.moveAmendment(id, action, request, actor(authentication));
  }

  private UUID actor(Authentication authentication) {
    return currentUserResolver
        .fromAuthentication(authentication)
        .orElseThrow(() -> new IllegalStateException("Authenticated user is required."))
        .auditUserId();
  }
}
