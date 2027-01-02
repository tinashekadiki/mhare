package zw.ac.uz.emhare.admissions.api.controller;

import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import zw.ac.uz.emhare.admissions.api.model.RollingAdmissionsRequests.*;
import zw.ac.uz.emhare.admissions.application.AdmissionOfferSummary;
import zw.ac.uz.emhare.admissions.application.AdmissionsProgrammeAssignmentService;
import zw.ac.uz.emhare.admissions.application.AdmissionsRollingWorkflowService;
import zw.ac.uz.emhare.admissions.application.AdmissionsWorkItemService;
import zw.ac.uz.emhare.admissions.application.AdmissionsWorkItemViews.*;
import zw.ac.uz.emhare.admissions.application.ApplicationIntakeAcademicYearBackfill;
import zw.ac.uz.emhare.admissions.application.DirectAdmissionOfferService;
import zw.ac.uz.emhare.admissions.application.DirectAdmissionOfferService.*;
import zw.ac.uz.emhare.admissions.integration.CoreIdentityClient;
import zw.ac.uz.emhare.common.security.permission.DeclaresPermissions;
import zw.ac.uz.emhare.common.security.permission.PermissionGroup;
import zw.ac.uz.emhare.common.security.permission.PermissionRisk;
import zw.ac.uz.emhare.common.security.permission.RequiresPermission;

/** Public rolling Admissions work-item and transition API. @author Tinashe K */
@RestController
@PermissionGroup(code = "ADMISSIONS_ROLLING_WORKFLOW", name = "Rolling admissions workflow")
@RequestMapping("/api/admissions")
public class AdmissionsRollingWorkflowController {
  private final AdmissionsWorkItemService workItemService;
  private final AdmissionsRollingWorkflowService workflowService;
  private final CoreIdentityClient coreIdentityClient;
  private final DirectAdmissionOfferService offerService;
  private final ApplicationIntakeAcademicYearBackfill intakeAcademicYearBackfill;
  private final AdmissionsProgrammeAssignmentService assignmentService;

  public AdmissionsRollingWorkflowController(
      AdmissionsWorkItemService workItemService,
      AdmissionsRollingWorkflowService workflowService,
      CoreIdentityClient coreIdentityClient,
      DirectAdmissionOfferService offerService,
      ApplicationIntakeAcademicYearBackfill intakeAcademicYearBackfill,
      AdmissionsProgrammeAssignmentService assignmentService) {
    this.workItemService = workItemService;
    this.workflowService = workflowService;
    this.coreIdentityClient = coreIdentityClient;
    this.offerService = offerService;
    this.intakeAcademicYearBackfill = intakeAcademicYearBackfill;
    this.assignmentService = assignmentService;
  }

  @PreAuthorize(
      "hasAnyAuthority('PERM_ADMISSIONS_RESEARCH_CASE_READ', 'PERM_ADMISSIONS_CASE_READ',"
          + " 'PERM_ADMISSIONS_APPLICATION_REVIEW', 'PERM_ADMISSIONS_ACADEMIC_UNIT_RECOMMEND')")
  @DeclaresPermissions({
    "ADMISSIONS_RESEARCH_CASE_READ",
    "ADMISSIONS_CASE_READ",
    "ADMISSIONS_APPLICATION_REVIEW",
    "ADMISSIONS_ACADEMIC_UNIT_RECOMMEND"
  })
  @GetMapping("/work-items")
  public WorkItemPage list(
      Authentication authentication,
      @RequestParam(value = "search", required = false) String search,
      @RequestParam(value = "stage", required = false) String stage,
      @RequestParam(value = "academicYearId", required = false) UUID academicYearId,
      @RequestParam(value = "intakeId", required = false) UUID intakeId,
      @RequestParam(value = "applicationTypeId", required = false) UUID applicationTypeId,
      @RequestParam(value = "programmeId", required = false) UUID programmeId,
      @RequestParam(value = "outcome", required = false) String outcome,
      @RequestParam(value = "page", defaultValue = "0") int page,
      @RequestParam(value = "size", defaultValue = "25") int size,
      @RequestParam java.util.Map<String, String> columns) {
    var profile = coreIdentityClient.syncCurrentUser(authentication);
    if (academicYearId != null && profile.hasCapability("ADMISSIONS_APPLICATION_REVIEW")) {
      try {
        intakeAcademicYearBackfill.backfill();
      } catch (RuntimeException exception) {
        // Best effort: the list still returns every application already scoped.
      }
    }
    return workItemService.list(
        search,
        stage,
        academicYearId,
        intakeId,
        applicationTypeId,
        programmeId,
        outcome,
        page,
        size,
        profile,
        columns);
  }

  @PreAuthorize(
      "hasAnyAuthority('PERM_ADMISSIONS_RESEARCH_CASE_READ', 'PERM_ADMISSIONS_CASE_READ',"
          + " 'PERM_ADMISSIONS_APPLICATION_REVIEW', 'PERM_ADMISSIONS_ACADEMIC_UNIT_RECOMMEND')")
  @DeclaresPermissions({
    "ADMISSIONS_RESEARCH_CASE_READ",
    "ADMISSIONS_CASE_READ",
    "ADMISSIONS_APPLICATION_REVIEW",
    "ADMISSIONS_ACADEMIC_UNIT_RECOMMEND"
  })
  @GetMapping("/work-items/{applicationId}/offers/{offerId}/documents/{documentId}")
  public OfferDocumentVersionView offerDocument(
      Authentication authentication,
      @PathVariable UUID applicationId,
      @PathVariable UUID offerId,
      @PathVariable UUID documentId) {
    return workItemService.offerDocument(
        applicationId, offerId, documentId, coreIdentityClient.syncCurrentUser(authentication));
  }

  @PreAuthorize(
      "hasAnyAuthority('PERM_ADMISSIONS_RESEARCH_CASE_READ', 'PERM_ADMISSIONS_CASE_READ',"
          + " 'PERM_ADMISSIONS_APPLICATION_REVIEW', 'PERM_ADMISSIONS_ACADEMIC_UNIT_RECOMMEND')")
  @DeclaresPermissions({
    "ADMISSIONS_RESEARCH_CASE_READ",
    "ADMISSIONS_CASE_READ",
    "ADMISSIONS_APPLICATION_REVIEW",
    "ADMISSIONS_ACADEMIC_UNIT_RECOMMEND"
  })
  @GetMapping("/work-items/{applicationId}/offers/{offerId}/documents")
  public AdmissionsWorkItemService.DocumentPage offerDocuments(
      Authentication authentication,
      @PathVariable UUID applicationId,
      @PathVariable UUID offerId,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "25") int size) {
    return workItemService.offerDocuments(
        applicationId, offerId, page, size, coreIdentityClient.syncCurrentUser(authentication));
  }

  @PreAuthorize(
      "hasAnyAuthority('PERM_ADMISSIONS_RESEARCH_CASE_READ', 'PERM_ADMISSIONS_CASE_READ',"
          + " 'PERM_ADMISSIONS_APPLICATION_REVIEW', 'PERM_ADMISSIONS_ACADEMIC_UNIT_RECOMMEND')")
  @DeclaresPermissions({
    "ADMISSIONS_RESEARCH_CASE_READ",
    "ADMISSIONS_CASE_READ",
    "ADMISSIONS_APPLICATION_REVIEW",
    "ADMISSIONS_ACADEMIC_UNIT_RECOMMEND"
  })
  @GetMapping("/work-items/{applicationId}")
  public WorkItemCase get(
      Authentication authentication, @PathVariable("applicationId") UUID applicationId) {
    return workItemService.get(applicationId, coreIdentityClient.syncCurrentUser(authentication));
  }

  @PreAuthorize(
      "hasAnyAuthority('PERM_ADMISSIONS_APPLICATION_REVIEW','PERM_ADMISSIONS_ACADEMIC_UNIT_RECOMMEND','PERM_ADMISSIONS_DECISION_MAKE','PERM_ADMISSIONS_CHOICE_CHANGE_DECIDE','PERM_ADMISSIONS_APPLICATION_WITHDRAW','PERM_ADMISSIONS_DECISION_CORRECTION_APPROVE')")
  @DeclaresPermissions({
    "ADMISSIONS_APPLICATION_REVIEW",
    "ADMISSIONS_ACADEMIC_UNIT_RECOMMEND",
    "ADMISSIONS_DECISION_MAKE",
    "ADMISSIONS_CHOICE_CHANGE_DECIDE",
    "ADMISSIONS_APPLICATION_WITHDRAW",
    "ADMISSIONS_DECISION_CORRECTION_APPROVE"
  })
  @GetMapping("/workflow-tasks")
  public WorkItemPage myTasks(
      Authentication authentication,
      @RequestParam(value = "search", required = false) String search,
      @RequestParam(value = "page", defaultValue = "0") int page,
      @RequestParam(value = "size", defaultValue = "25") int size,
      @RequestParam java.util.Map<String, String> columns) {
    return workItemService.listMyTasks(
        search, page, size, coreIdentityClient.syncCurrentUser(authentication), columns);
  }

  @PreAuthorize(
      "hasAuthority('PERM_ADMISSIONS_APPLICATION_REVIEW') or"
          + " (hasAnyAuthority('PERM_ADMISSIONS_CASE_READ','PERM_ADMISSIONS_RESEARCH_CASE_READ')"
          + " and hasAnyAuthority('PERM_ADMISSIONS_QUALIFICATION_VERIFY','PERM_ADMISSIONS_RESEARCH_QUALIFICATION_VERIFY'))")
  @DeclaresPermissions({
    "ADMISSIONS_APPLICATION_REVIEW",
    "ADMISSIONS_CASE_READ",
    "ADMISSIONS_RESEARCH_CASE_READ",
    "ADMISSIONS_RESEARCH_QUALIFICATION_VERIFY",
    "ADMISSIONS_QUALIFICATION_VERIFY"
  })
  @PostMapping("/applications/{applicationId}/verification/recheck")
  public WorkItemCase recheckVerification(
      Authentication authentication, @PathVariable("applicationId") UUID applicationId) {
    var profile = coreIdentityClient.syncCurrentUser(authentication);
    // Refresh the evidence projection before retrying a previously interrupted transition.
    workItemService.prepareVerification(applicationId, profile);
    workflowService.advance(applicationId, profile.user().id());
    return workItemService.get(applicationId, profile);
  }

  @RequiresPermission(
      value = "ADMISSIONS_ACADEMIC_UNIT_RECOMMEND",
      name = "Record academic unit recommendations",
      scopes = {"ACADEMIC_UNIT"})
  @PostMapping("/applications/{applicationId}/choices/{choiceId}/academic-recommendation")
  public WorkItemCase recommend(
      Authentication authentication,
      @PathVariable("applicationId") UUID applicationId,
      @PathVariable("choiceId") UUID choiceId,
      @Valid @RequestBody AcademicRecommendationRequest request) {
    var profile = coreIdentityClient.syncCurrentUser(authentication);
    workflowService.recommend(
        applicationId, choiceId, request.recommendation(), request.reason(), profile);
    return workItemService.get(applicationId, profile);
  }

  @RequiresPermission(
      value = "ADMISSIONS_DECISION_MAKE",
      name = "Make admission decisions",
      scopes = {"INSTITUTION", "ACADEMIC_UNIT"},
      risk = PermissionRisk.CRITICAL)
  @PostMapping("/applications/{applicationId}/choices/{choiceId}/academic-recommendation/return")
  public WorkItemCase returnRecommendation(
      Authentication authentication,
      @PathVariable("applicationId") UUID applicationId,
      @PathVariable("choiceId") UUID choiceId,
      @Valid @RequestBody RecommendationReturnRequest request) {
    var profile = coreIdentityClient.syncCurrentUser(authentication);
    workflowService.returnRecommendation(applicationId, choiceId, request.reason(), profile);
    return workItemService.get(applicationId, profile);
  }

  @RequiresPermission(
      value = "ADMISSIONS_DECISION_MAKE",
      name = "Make admission decisions",
      scopes = {"INSTITUTION", "ACADEMIC_UNIT"},
      risk = PermissionRisk.CRITICAL)
  @PostMapping("/applications/{applicationId}/choices/{choiceId}/decision")
  public AdmissionOfferSummary decide(
      Authentication authentication,
      @PathVariable("applicationId") UUID applicationId,
      @PathVariable("choiceId") UUID choiceId,
      @Valid @RequestBody AdmissionDecisionRequest request) {
    var profile = coreIdentityClient.syncCurrentUser(authentication);
    return workflowService.decide(
        applicationId, choiceId, request.decision(), request.reason(), profile);
  }

  @RequiresPermission(
      value = "ADMISSIONS_DECISION_REVERSE",
      name = "Reverse a programme rejection",
      risk = PermissionRisk.CRITICAL)
  @PostMapping("/applications/{applicationId}/choices/{choiceId}/rejection-reversal")
  public WorkItemCase reverseRejection(
      Authentication authentication,
      @PathVariable("applicationId") UUID applicationId,
      @PathVariable("choiceId") UUID choiceId,
      @Valid @RequestBody RejectionReversalRequest request) {
    var profile = coreIdentityClient.syncCurrentUser(authentication);
    workflowService.reverseRejection(
        applicationId, choiceId, request.reason(), profile.user().id());
    return workItemService.get(applicationId, profile);
  }

  @RequiresPermission(
      value = "ADMISSIONS_PROGRAMME_ASSIGN",
      name = "Assign a programme to an application",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/applications/{applicationId}/programme-assignment")
  public WorkItemCase assignProgramme(
      Authentication authentication,
      @PathVariable("applicationId") UUID applicationId,
      @Valid @RequestBody ProgrammeAssignmentRequest request) {
    var profile = coreIdentityClient.syncCurrentUser(authentication);
    assignmentService.assign(
        applicationId,
        request.programmeId(),
        request.entryOptionIds(),
        request.reason(),
        profile.user().id());
    return workItemService.get(applicationId, profile);
  }

  @RequiresPermission(
      value = "ADMISSIONS_OFFER_MANAGE",
      name = "Manage admission offers",
      risk = PermissionRisk.ELEVATED)
  @PutMapping("/offers/{offerId}")
  public AdmissionOfferSummary updateOffer(
      Authentication authentication,
      @PathVariable("offerId") UUID offerId,
      @Valid @RequestBody UpdateOfferRequest request) {
    return offerService.update(
        offerId,
        request.offerType(),
        request.conditionsText(),
        request.conditions(),
        coreIdentityClient.syncCurrentUser(authentication).user().id(),
        authorization(authentication));
  }

  @RequiresPermission(
      value = "ADMISSIONS_OFFER_MANAGE",
      name = "Manage admission offers",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/offers/{offerId}/document-generation")
  public DocumentGenerationResult generateDocument(
      Authentication authentication, @PathVariable("offerId") UUID offerId) {
    var profile = coreIdentityClient.syncCurrentUser(authentication);
    return offerService.generate(offerId, profile.user().id(), authorization(authentication));
  }

  @RequiresPermission(
      value = "ADMISSIONS_OFFER_MANAGE",
      name = "Manage admission offers",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/offers/{offerId}/publish-and-send")
  public PublicationResult publishAndSend(
      Authentication authentication, @PathVariable("offerId") UUID offerId) {
    var profile = coreIdentityClient.syncCurrentUser(authentication);
    return offerService.publishAndSend(offerId, profile.user().id());
  }

  @RequiresPermission(
      value = "ADMISSIONS_OFFER_POSTAL_DISPATCH",
      name = "Record postal offer dispatch",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/offers/{offerId}/publications/{publicationId}/postal-dispatches")
  public PostalDispatchView recordPostalDispatch(
      Authentication authentication,
      @PathVariable UUID offerId,
      @PathVariable UUID publicationId,
      @Valid @RequestBody PostalDispatchRequest request) {
    return offerService.recordPostage(
        offerId,
        publicationId,
        request.requestId(),
        request.recipientAddress(),
        request.trackingReference(),
        request.postedAt(),
        coreIdentityClient.syncCurrentUser(authentication).user().id());
  }

  private String authorization(Authentication authentication) {
    if (authentication instanceof JwtAuthenticationToken jwtAuthenticationToken) {
      return "Bearer " + jwtAuthenticationToken.getToken().getTokenValue();
    }
    throw new IllegalStateException(
        "JWT authentication is required for governed offer-letter pricing.");
  }

  @RequiresPermission(
      value = "ADMISSIONS_OFFER_MANAGE",
      name = "Manage admission offers",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/offers/{offerId}/email-retry")
  public PublicationResult retryEmail(
      Authentication authentication,
      @PathVariable("offerId") UUID offerId,
      @Valid @RequestBody EmailRetryRequest request) {
    var profile = coreIdentityClient.syncCurrentUser(authentication);
    return offerService.retryEmail(offerId, request.reason(), profile.user().id());
  }
}
