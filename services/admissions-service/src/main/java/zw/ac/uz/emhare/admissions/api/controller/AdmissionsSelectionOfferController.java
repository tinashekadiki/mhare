package zw.ac.uz.emhare.admissions.api.controller;

import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import zw.ac.uz.emhare.admissions.*;
import zw.ac.uz.emhare.admissions.api.model.*;
import zw.ac.uz.emhare.admissions.application.AdmissionOfferSummary;
import zw.ac.uz.emhare.admissions.application.AdmissionRequirementSetSummary;
import zw.ac.uz.emhare.admissions.application.AdmissionsSelectionOfferService;
import zw.ac.uz.emhare.admissions.application.ApplicationTypeSummary;
import zw.ac.uz.emhare.admissions.application.OfferBatchSummary;
import zw.ac.uz.emhare.admissions.application.SelectionDecisionSummary;
import zw.ac.uz.emhare.admissions.application.SelectionRoundSummary;
import zw.ac.uz.emhare.admissions.application.command.*;
import zw.ac.uz.emhare.admissions.integration.CoreIdentityClient;
import zw.ac.uz.emhare.admissions.integration.CoreIdentityClient.CoreCurrentUserProfile;
import zw.ac.uz.emhare.common.security.permission.PermissionGroup;
import zw.ac.uz.emhare.common.security.permission.PermissionRisk;
import zw.ac.uz.emhare.common.security.permission.RequiresPermission;
import zw.ac.uz.emhare.common.security.permission.SelfServiceEndpoint;

/**
 * @author Tinashe K
 */
@RestController
@PermissionGroup(code = "ADMISSIONS_SELECTION_AND_OFFERS", name = "Selection and offers")
@RequestMapping("/api/admissions")
public class AdmissionsSelectionOfferController {

  private final AdmissionsSelectionOfferService workflowService;
  private final CoreIdentityClient coreIdentityClient;

  public AdmissionsSelectionOfferController(
      AdmissionsSelectionOfferService workflowService, CoreIdentityClient coreIdentityClient) {
    this.workflowService = workflowService;
    this.coreIdentityClient = coreIdentityClient;
  }

  @org.springframework.security.access.prepost.PreAuthorize(
      "hasAnyAuthority('PERM_ADMISSIONS_SETUP_MANAGE', 'PERM_ACADEMIC_SETUP_INTAKE_OPEN')")
  @zw.ac.uz.emhare.common.security.permission.DeclaresPermissions({
    "ADMISSIONS_SETUP_MANAGE",
    "ACADEMIC_SETUP_INTAKE_OPEN"
  })
  @GetMapping("/application-types")
  public List<ApplicationTypeSummary> applicationTypes() {
    return workflowService.listApplicationTypes();
  }

  @RequiresPermission(
      value = "ADMISSIONS_SETUP_MANAGE",
      name = "Manage admissions setup",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/application-types")
  @ResponseStatus(HttpStatus.CREATED)
  public ApplicationTypeSummary createApplicationType(
      @Valid @RequestBody CreateApplicationTypeRequest request) {
    return workflowService.createApplicationType(
        request.code(),
        request.name(),
        request.requiresEmploymentHistory(),
        request.requiresReferees(),
        request.financeFeeStructureId(),
        request.financeFeeStructureCode(),
        request.financeFeeStructureName(),
        request.active());
  }

  @RequiresPermission(
      value = "ADMISSIONS_SETUP_MANAGE",
      name = "Manage admissions setup",
      risk = PermissionRisk.ELEVATED)
  @PutMapping("/application-types/{applicationTypeId}")
  public ApplicationTypeSummary updateApplicationType(
      @PathVariable("applicationTypeId") UUID applicationTypeId,
      @Valid @RequestBody UpdateApplicationTypeRequest request) {
    return workflowService.updateApplicationType(
        applicationTypeId,
        request.name(),
        request.requiresEmploymentHistory(),
        request.requiresReferees(),
        request.financeFeeStructureId(),
        request.financeFeeStructureCode(),
        request.financeFeeStructureName(),
        request.active(),
        request.changeReason(),
        request.expectedVersion());
  }

  @RequiresPermission(
      value = "ADMISSIONS_SETUP_MANAGE",
      name = "Manage admissions setup",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/application-types/{applicationTypeId}/retire")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void retireApplicationType(
      @PathVariable("applicationTypeId") UUID id,
      @Valid @RequestBody RetireApplicationTypeRequest request,
      Authentication authentication) {
    workflowService.retireApplicationType(id, currentUser(authentication).user().id(), request);
  }

  @RequiresPermission(
      value = "ADMISSIONS_APPLICATION_REVIEW",
      name = "Review applications",
      scopes = {"INSTITUTION", "ACADEMIC_UNIT"})
  @GetMapping("/requirement-sets")
  public List<AdmissionRequirementSetSummary> requirementSets() {
    return workflowService.listRequirementSets();
  }

  @RequiresPermission(
      value = "ADMISSIONS_SETUP_MANAGE",
      name = "Manage admissions setup",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/requirement-sets")
  @ResponseStatus(HttpStatus.CREATED)
  public AdmissionRequirementSetSummary createRequirementSet(
      @Valid @RequestBody CreateAdmissionRequirementSetRequest request) {
    return workflowService.createRequirementSet(
        request.criteriaSourceId(),
        request.programmeId(),
        request.applicationTypeId(),
        request.intakeId(),
        request.versionCode(),
        request.effectiveFrom(),
        request.effectiveTo(),
        request.minimumTotalPoints(),
        request.maleCutoffPoints(),
        request.femaleCutoffPoints(),
        request.requiresEnglish(),
        request.requiresMathematics(),
        request.requiresScience(),
        request.requiresMathematicsOrScience(),
        request.advancedRules(),
        request.advancedRulesVersion(),
        request.subjectRequirements() == null
            ? java.util.List.of()
            : request.subjectRequirements().stream()
                .map(
                    subject ->
                        new AdmissionsSelectionOfferService.SubjectRequirementInput(
                            subject.level(),
                            subject.subjectId(),
                            subject.subjectGroupCode(),
                            subject.requirementType(),
                            subject.minimumGrade(),
                            subject.minimumPoints(),
                            subject.minimumCount(),
                            subject.weight(),
                            subject.sortOrder()))
                .toList(),
        request.qualificationGroups() == null
            ? java.util.List.of()
            : request.qualificationGroups().stream()
                .map(
                    group ->
                        new AdmissionsSelectionOfferService.QualificationRequirementGroupInput(
                            group.code(),
                            group.name(),
                            group.minimumSatisfiedItems(),
                            group.sortOrder(),
                            group.items().stream()
                                .map(
                                    item ->
                                        new AdmissionsSelectionOfferService
                                            .QualificationRequirementItemInput(
                                            item.qualificationLevel(),
                                            item.minimumCount(),
                                            item.minimumTotalPoints(),
                                            item.minimumDurationMonths(),
                                            item.sortOrder()))
                                .toList()))
                .toList());
  }

  @RequiresPermission(
      value = "ADMISSIONS_SETUP_MANAGE",
      name = "Manage admissions setup",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/requirement-sets/{requirementSetId}/approve")
  public AdmissionRequirementSetSummary approveRequirementSet(
      Authentication authentication, @PathVariable("requirementSetId") UUID requirementSetId) {
    return workflowService.approveRequirementSet(
        requirementSetId, currentUser(authentication).user().id());
  }

  @RequiresPermission(
      value = "ADMISSIONS_ACADEMIC_REVIEW_RELEASE",
      name = "Release academic reviews")
  @GetMapping("/selection-rounds")
  public List<SelectionRoundSummary> selectionRounds() {
    return workflowService.listSelectionRounds();
  }

  @RequiresPermission(
      value = "ADMISSIONS_APPLICATION_REVIEW",
      name = "Review applications",
      scopes = {"INSTITUTION", "ACADEMIC_UNIT"})
  @GetMapping("/selection-rounds/{selectionRoundId}/decisions")
  public List<SelectionDecisionSummary> selectionDecisions(
      @PathVariable("selectionRoundId") UUID selectionRoundId) {
    return workflowService.listSelectionDecisions(selectionRoundId);
  }

  @RequiresPermission(
      value = "ADMISSIONS_OFFER_MANAGE",
      name = "Manage admission offers",
      risk = PermissionRisk.ELEVATED)
  @GetMapping("/offer-batches")
  public List<OfferBatchSummary> offerBatches() {
    return workflowService.listOfferBatches();
  }

  @RequiresPermission(
      value = "ADMISSIONS_OFFER_MANAGE",
      name = "Manage admission offers",
      risk = PermissionRisk.ELEVATED)
  @GetMapping("/offers")
  public List<AdmissionOfferSummary> offers() {
    return workflowService.listOffers();
  }

  @SelfServiceEndpoint
  @GetMapping("/offers/mine")
  public List<AdmissionOfferSummary> myOffers(Authentication authentication) {
    return workflowService.listApplicantOffers(currentUser(authentication).user().id());
  }

  @org.springframework.security.access.prepost.PreAuthorize(
      "hasAnyAuthority('PERM_ADMISSIONS_APPLICATION_REVIEW','PERM_ADMISSIONS_OFFER_MANAGE')")
  @zw.ac.uz.emhare.common.security.permission.DeclaresPermissions({
    "ADMISSIONS_APPLICATION_REVIEW",
    "ADMISSIONS_OFFER_MANAGE"
  })
  @PostMapping("/offers/{offerId}/conditions/{conditionId}/resolve")
  public AdmissionOfferSummary resolveOfferCondition(
      Authentication authentication,
      @PathVariable UUID offerId,
      @PathVariable UUID conditionId,
      @Valid @RequestBody ResolveOfferConditionRequest request) {
    return workflowService.resolveOfferCondition(
        offerId,
        conditionId,
        request.resolution(),
        request.notes(),
        currentUser(authentication).user().id());
  }

  @RequiresPermission(
      value = "ADMISSIONS_APPLICATION_REVIEW",
      name = "Review applications",
      scopes = {"INSTITUTION", "ACADEMIC_UNIT"})
  @PostMapping("/offers/{offerId}/withdraw")
  public AdmissionOfferSummary withdrawOffer(
      Authentication authentication,
      @PathVariable UUID offerId,
      @Valid @RequestBody WithdrawOfferRequest request) {
    return workflowService.withdrawOffer(
        offerId, request.reason(), currentUser(authentication).user().id());
  }

  @RequiresPermission(
      value = "ADMISSIONS_APPLICATION_REVIEW",
      name = "Review applications",
      scopes = {"INSTITUTION", "ACADEMIC_UNIT"})
  @PostMapping("/offers/{offerId}/expire")
  public AdmissionOfferSummary expireOffer(
      Authentication authentication, @PathVariable UUID offerId) {
    return workflowService.expireOffer(offerId, currentUser(authentication).user().id());
  }

  @org.springframework.security.access.prepost.PreAuthorize(
      "#request.response() == 'DECLINED' ? @portalAccessGuard.permits(authentication, 'ADMISSIONS')"
          + " : @admissionEligibility.canApply(authentication)")
  @zw.ac.uz.emhare.common.security.permission.ScopedPermission(
      value = "ADMISSIONS_APPLICATION_APPLY",
      name = "Apply for admission",
      scopes = {"SELF"})
  @PostMapping("/offers/{offerId}/response")
  public AdmissionOfferSummary respondToOffer(
      Authentication authentication,
      @PathVariable UUID offerId,
      @Valid @RequestBody OfferResponseRequest request) {
    return workflowService.respondToOffer(
        offerId, currentUser(authentication).user().id(), request.response(), request.notes());
  }

  private CoreCurrentUserProfile currentUser(Authentication authentication) {
    return coreIdentityClient.syncCurrentUser(authentication);
  }
}
