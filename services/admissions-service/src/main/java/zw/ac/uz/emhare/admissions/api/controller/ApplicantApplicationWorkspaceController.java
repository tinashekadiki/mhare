package zw.ac.uz.emhare.admissions.api.controller;

import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import zw.ac.uz.emhare.admissions.*;
import zw.ac.uz.emhare.admissions.api.model.*;
import zw.ac.uz.emhare.admissions.api.model.ApplicantWorkspaceRequests.AcceptDeclarationRequest;
import zw.ac.uz.emhare.admissions.api.model.ApplicantWorkspaceRequests.AddQualificationResultsRequest;
import zw.ac.uz.emhare.admissions.api.model.ApplicantWorkspaceRequests.QualificationDecisionRequest;
import zw.ac.uz.emhare.admissions.api.model.ApplicantWorkspaceRequests.ReplaceProfessionalAchievementsRequest;
import zw.ac.uz.emhare.admissions.api.model.ApplicantWorkspaceRequests.ReplaceProgrammeChoicesRequest;
import zw.ac.uz.emhare.admissions.api.model.ApplicantWorkspaceRequests.SaveEmploymentRequest;
import zw.ac.uz.emhare.admissions.api.model.ApplicantWorkspaceRequests.SaveNextOfKinRequest;
import zw.ac.uz.emhare.admissions.api.model.ApplicantWorkspaceRequests.SaveOwnProfileRequest;
import zw.ac.uz.emhare.admissions.api.model.ApplicantWorkspaceRequests.SavePriorUzDeclarationRequest;
import zw.ac.uz.emhare.admissions.api.model.ApplicantWorkspaceRequests.SaveQualificationAggregateRequest;
import zw.ac.uz.emhare.admissions.api.model.ApplicantWorkspaceRequests.SaveQualificationResultRequest;
import zw.ac.uz.emhare.admissions.api.model.ApplicantWorkspaceRequests.SaveQualificationSittingRequest;
import zw.ac.uz.emhare.admissions.api.model.ApplicantWorkspaceRequests.SaveRefereeRequest;
import zw.ac.uz.emhare.admissions.api.model.QualificationStageRequest;
import zw.ac.uz.emhare.admissions.api.model.SchoolAttendanceRequest;
import zw.ac.uz.emhare.admissions.application.AdmissionsRollingWorkflowService;
import zw.ac.uz.emhare.admissions.application.ApplicantApplicationWorkspaceService;
import zw.ac.uz.emhare.admissions.application.ApplicantApplicationWorkspaceViews.ApplicationWorkspace;
import zw.ac.uz.emhare.admissions.application.ApplicantApplicationWorkspaceViews.QualificationSittingSummary;
import zw.ac.uz.emhare.admissions.application.ApplicantApplicationWorkspaceViews.SchoolAttendanceSummary;
import zw.ac.uz.emhare.admissions.application.ApplicantApplicationWorkspaceViews.VerificationQueue;
import zw.ac.uz.emhare.admissions.application.ApplicantDocumentPrefillService;
import zw.ac.uz.emhare.admissions.application.ApplicantDocumentPrefillService.ApplicantDocumentPrefill;
import zw.ac.uz.emhare.admissions.application.command.*;
import zw.ac.uz.emhare.admissions.application.command.CreateQualificationResultCommand;
import zw.ac.uz.emhare.admissions.application.command.UpdateApplicantProfileCommand;
import zw.ac.uz.emhare.admissions.domain.model.ProgrammeChoiceSelection;
import zw.ac.uz.emhare.admissions.integration.CoreIdentityClient;
import zw.ac.uz.emhare.admissions.integration.CoreIdentityClient.CoreCurrentUserProfile;
import zw.ac.uz.emhare.common.security.permission.DeclaresPermissions;
import zw.ac.uz.emhare.common.security.permission.PermissionGroup;
import zw.ac.uz.emhare.common.security.permission.RequiresPermission;
import zw.ac.uz.emhare.common.security.permission.SelfServiceEndpoint;

/** Applicant workspace and staff verification endpoints. @author Tinashe K */
@RestController
@PermissionGroup(code = "ADMISSIONS_APPLICANT_WORKSPACE", name = "Applicant workspace")
@RequestMapping("/api/admissions")
public class ApplicantApplicationWorkspaceController {

  private final ApplicantApplicationWorkspaceService workspaceService;
  private final CoreIdentityClient coreIdentityClient;
  private final AdmissionsRollingWorkflowService rollingWorkflowService;
  private final ApplicantDocumentPrefillService documentPrefillService;

  public ApplicantApplicationWorkspaceController(
      ApplicantApplicationWorkspaceService workspaceService,
      CoreIdentityClient coreIdentityClient,
      AdmissionsRollingWorkflowService rollingWorkflowService,
      ApplicantDocumentPrefillService documentPrefillService) {
    this.workspaceService = workspaceService;
    this.coreIdentityClient = coreIdentityClient;
    this.rollingWorkflowService = rollingWorkflowService;
    this.documentPrefillService = documentPrefillService;
  }

  @SelfServiceEndpoint
  @PostMapping("/applications/{applicationId}/schools")
  public SchoolAttendanceSummary createSchool(
      Authentication authentication,
      @PathVariable UUID applicationId,
      @Valid @RequestBody SchoolAttendanceRequest request) {
    return workspaceService.saveSchool(
        applicationId, currentUser(authentication).user().id(), null, request);
  }

  @SelfServiceEndpoint
  @PutMapping("/applications/{applicationId}/schools/{schoolId}")
  public SchoolAttendanceSummary updateSchool(
      Authentication authentication,
      @PathVariable UUID applicationId,
      @PathVariable UUID schoolId,
      @Valid @RequestBody SchoolAttendanceRequest request) {
    return workspaceService.saveSchool(
        applicationId, currentUser(authentication).user().id(), schoolId, request);
  }

  @SelfServiceEndpoint
  @DeleteMapping("/applications/{applicationId}/schools/{schoolId}")
  public void removeSchool(
      Authentication authentication,
      @PathVariable UUID applicationId,
      @PathVariable UUID schoolId,
      @RequestParam long expectedVersion) {
    workspaceService.removeSchool(
        applicationId, currentUser(authentication).user().id(), schoolId, expectedVersion);
  }

  @SelfServiceEndpoint
  @GetMapping("/applications/{applicationId}/workspace")
  public ApplicationWorkspace workspace(
      Authentication authentication, @PathVariable("applicationId") UUID applicationId) {
    return workspaceService.applicantWorkspace(
        applicationId, currentUser(authentication).user().id());
  }

  @SelfServiceEndpoint
  @GetMapping("/applications/{applicationId}/documents/{documentId}/prefill")
  public ApplicantDocumentPrefill documentPrefill(
      Authentication authentication,
      @PathVariable("applicationId") UUID applicationId,
      @PathVariable("documentId") UUID documentId,
      @RequestParam(name = "qualificationLevel", required = false) String qualificationLevel) {
    return documentPrefillService.prefill(
        applicationId, currentUser(authentication).user().id(), documentId, qualificationLevel);
  }

  @RequiresPermission(
      value = "ADMISSIONS_APPLICATION_REVIEW",
      name = "Review applications",
      scopes = {"INSTITUTION", "ACADEMIC_UNIT"})
  @GetMapping("/applications/{applicationId}/workspace/staff")
  public ApplicationWorkspace staffWorkspace(@PathVariable("applicationId") UUID applicationId) {
    return workspaceService.staffWorkspace(applicationId);
  }

  @SelfServiceEndpoint
  @PutMapping("/applications/{applicationId}/profile")
  public ApplicationWorkspace saveProfile(
      Authentication authentication,
      @PathVariable("applicationId") UUID applicationId,
      @Valid @RequestBody SaveOwnProfileRequest request) {
    return workspaceService.saveOwnProfile(
        applicationId,
        currentUser(authentication).user().id(),
        profileCommand(request, "Applicant autosave before submission."));
  }

  private UpdateApplicantProfileCommand profileCommand(
      SaveOwnProfileRequest request, String reason) {
    return new UpdateApplicantProfileCommand(
        request.applicantCategoryCode(),
        request.titleCode(),
        request.firstName(),
        request.middleNames(),
        request.lastName(),
        request.dateOfBirth(),
        request.genderCode(),
        request.maritalStatusCode(),
        request.nationalIdNumber(),
        request.passportNumber(),
        request.countryId(),
        request.nationalityCountryId(),
        request.placeOfBirth(),
        request.disabilityStatusCode(),
        request.specialNeeds(),
        request.sponsorTypeCode(),
        request.staffSponsorship(),
        request.primaryEmail(),
        request.primaryPhone(),
        request.postalAddress(),
        request.residentialAddress(),
        reason,
        request.expectedVersion());
  }

  @SelfServiceEndpoint
  @PostMapping("/applications/{applicationId}/next-of-kin")
  @ResponseStatus(HttpStatus.CREATED)
  public ApplicationWorkspace addNextOfKin(
      Authentication authentication,
      @PathVariable("applicationId") UUID applicationId,
      @Valid @RequestBody SaveNextOfKinRequest request) {
    return saveNextOfKin(authentication, applicationId, null, request);
  }

  @SelfServiceEndpoint
  @PutMapping("/applications/{applicationId}/next-of-kin/{nextOfKinId}")
  public ApplicationWorkspace updateNextOfKin(
      Authentication authentication,
      @PathVariable("applicationId") UUID applicationId,
      @PathVariable("nextOfKinId") UUID nextOfKinId,
      @Valid @RequestBody SaveNextOfKinRequest request) {
    return saveNextOfKin(authentication, applicationId, nextOfKinId, request);
  }

  @SelfServiceEndpoint
  @DeleteMapping("/applications/{applicationId}/next-of-kin/{nextOfKinId}")
  public ApplicationWorkspace deleteNextOfKin(
      Authentication authentication,
      @PathVariable("applicationId") UUID applicationId,
      @PathVariable("nextOfKinId") UUID nextOfKinId,
      @RequestParam("expectedVersion") long expectedVersion) {
    return workspaceService.deleteNextOfKin(
        applicationId, currentUser(authentication).user().id(), nextOfKinId, expectedVersion);
  }

  @SelfServiceEndpoint
  @PostMapping("/applications/{applicationId}/employment-history")
  @ResponseStatus(HttpStatus.CREATED)
  public ApplicationWorkspace addEmployment(
      Authentication authentication,
      @PathVariable("applicationId") UUID applicationId,
      @Valid @RequestBody SaveEmploymentRequest request) {
    return saveEmployment(authentication, applicationId, null, request);
  }

  @SelfServiceEndpoint
  @PutMapping("/applications/{applicationId}/employment-history/{employmentId}")
  public ApplicationWorkspace updateEmployment(
      Authentication authentication,
      @PathVariable("applicationId") UUID applicationId,
      @PathVariable("employmentId") UUID employmentId,
      @Valid @RequestBody SaveEmploymentRequest request) {
    return saveEmployment(authentication, applicationId, employmentId, request);
  }

  @SelfServiceEndpoint
  @DeleteMapping("/applications/{applicationId}/employment-history/{employmentId}")
  public ApplicationWorkspace deleteEmployment(
      Authentication authentication,
      @PathVariable("applicationId") UUID applicationId,
      @PathVariable("employmentId") UUID employmentId,
      @RequestParam("expectedVersion") long expectedVersion) {
    return workspaceService.deleteEmployment(
        applicationId, currentUser(authentication).user().id(), employmentId, expectedVersion);
  }

  @SelfServiceEndpoint
  @PostMapping("/applications/{applicationId}/referees")
  @ResponseStatus(HttpStatus.CREATED)
  public ApplicationWorkspace addReferee(
      Authentication authentication,
      @PathVariable("applicationId") UUID applicationId,
      @Valid @RequestBody SaveRefereeRequest request) {
    return saveReferee(authentication, applicationId, null, request);
  }

  @SelfServiceEndpoint
  @PutMapping("/applications/{applicationId}/referees/{refereeId}")
  public ApplicationWorkspace updateReferee(
      Authentication authentication,
      @PathVariable("applicationId") UUID applicationId,
      @PathVariable("refereeId") UUID refereeId,
      @Valid @RequestBody SaveRefereeRequest request) {
    return saveReferee(authentication, applicationId, refereeId, request);
  }

  @SelfServiceEndpoint
  @DeleteMapping("/applications/{applicationId}/referees/{refereeId}")
  public ApplicationWorkspace deleteReferee(
      Authentication authentication,
      @PathVariable("applicationId") UUID applicationId,
      @PathVariable("refereeId") UUID refereeId,
      @RequestParam("expectedVersion") long expectedVersion) {
    return workspaceService.deleteReferee(
        applicationId, currentUser(authentication).user().id(), refereeId, expectedVersion);
  }

  @SelfServiceEndpoint
  @PostMapping("/applications/{applicationId}/referees/{refereeId}/invitation")
  public ApplicationWorkspace resendRefereeInvitation(
      Authentication authentication,
      @PathVariable("applicationId") UUID applicationId,
      @PathVariable("refereeId") UUID refereeId,
      @RequestParam("expectedVersion") long expectedVersion) {
    return workspaceService.resendRefereeInvitation(
        applicationId, currentUser(authentication).user().id(), refereeId, expectedVersion);
  }

  @SelfServiceEndpoint
  @PutMapping("/applications/{applicationId}/prior-uz-declaration")
  public ApplicationWorkspace savePriorUzDeclaration(
      Authentication authentication,
      @PathVariable("applicationId") UUID applicationId,
      @Valid @RequestBody SavePriorUzDeclarationRequest request) {
    return workspaceService.savePriorUzDeclaration(
        applicationId,
        currentUser(authentication).user().id(),
        request.previouslyStudiedAtUz(),
        request.registrationNumber(),
        request.enrolmentStartedOn(),
        request.enrolmentEndedOn(),
        request.previouslyAcceptedOffer(),
        request.previouslyTookUpPlace());
  }

  @SelfServiceEndpoint
  @PutMapping("/applications/{applicationId}/professional-achievements")
  public ApplicationWorkspace replaceProfessionalAchievements(
      Authentication authentication,
      @PathVariable("applicationId") UUID applicationId,
      @Valid @RequestBody ReplaceProfessionalAchievementsRequest request) {
    return workspaceService.replaceProfessionalAchievements(
        applicationId,
        currentUser(authentication).user().id(),
        request.declaredNone(),
        request.achievements().stream()
            .map(
                achievement ->
                    new ApplicantApplicationWorkspaceService.ProfessionalAchievementInput(
                        achievement.type(),
                        achievement.title(),
                        achievement.organisation(),
                        achievement.achievedOn(),
                        achievement.description()))
            .toList());
  }

  @SelfServiceEndpoint
  @PostMapping("/applications/{applicationId}/qualifications")
  @ResponseStatus(HttpStatus.CREATED)
  public ApplicationWorkspace addQualification(
      Authentication authentication,
      @PathVariable("applicationId") UUID applicationId,
      @Valid @RequestBody SaveQualificationSittingRequest request) {
    return saveQualification(authentication, applicationId, null, request);
  }

  @SelfServiceEndpoint
  @PutMapping("/applications/{applicationId}/qualifications/{sittingId}")
  public ApplicationWorkspace updateQualification(
      Authentication authentication,
      @PathVariable("applicationId") UUID applicationId,
      @PathVariable("sittingId") UUID sittingId,
      @Valid @RequestBody SaveQualificationSittingRequest request) {
    return saveQualification(authentication, applicationId, sittingId, request);
  }

  @SelfServiceEndpoint
  @DeleteMapping("/applications/{applicationId}/qualifications/{sittingId}")
  public ApplicationWorkspace deleteQualification(
      Authentication authentication,
      @PathVariable("applicationId") UUID applicationId,
      @PathVariable("sittingId") UUID sittingId,
      @RequestParam("expectedVersion") long expectedVersion) {
    return workspaceService.deleteQualificationSitting(
        applicationId, currentUser(authentication).user().id(), sittingId, expectedVersion);
  }

  @SelfServiceEndpoint
  @PutMapping("/applications/{applicationId}/qualification-stage")
  public ApplicationWorkspace saveQualificationStage(
      Authentication authentication,
      @PathVariable("applicationId") UUID applicationId,
      @Valid @RequestBody QualificationStageRequest request) {
    return workspaceService.saveQualificationStage(
        applicationId, currentUser(authentication).user().id(), request);
  }

  @SelfServiceEndpoint
  @PostMapping("/applications/{applicationId}/qualification-aggregates")
  @ResponseStatus(HttpStatus.CREATED)
  public ApplicationWorkspace addQualificationAggregate(
      Authentication authentication,
      @PathVariable("applicationId") UUID applicationId,
      @Valid @RequestBody SaveQualificationAggregateRequest request) {
    return saveQualificationAggregate(authentication, applicationId, null, request);
  }

  @SelfServiceEndpoint
  @PutMapping("/applications/{applicationId}/qualification-aggregates/{sittingId}")
  public ApplicationWorkspace updateQualificationAggregate(
      Authentication authentication,
      @PathVariable("applicationId") UUID applicationId,
      @PathVariable("sittingId") UUID sittingId,
      @Valid @RequestBody SaveQualificationAggregateRequest request) {
    return saveQualificationAggregate(authentication, applicationId, sittingId, request);
  }

  @SelfServiceEndpoint
  @PostMapping("/applications/{applicationId}/qualifications/{sittingId}/results")
  @ResponseStatus(HttpStatus.CREATED)
  public ApplicationWorkspace addQualificationResult(
      Authentication authentication,
      @PathVariable("applicationId") UUID applicationId,
      @PathVariable("sittingId") UUID sittingId,
      @Valid @RequestBody SaveQualificationResultRequest request) {
    return saveQualificationResult(authentication, applicationId, sittingId, null, request);
  }

  @SelfServiceEndpoint
  @PostMapping("/applications/{applicationId}/qualifications/{sittingId}/results/batch")
  @ResponseStatus(HttpStatus.CREATED)
  public ApplicationWorkspace addQualificationResults(
      Authentication authentication,
      @PathVariable("applicationId") UUID applicationId,
      @PathVariable("sittingId") UUID sittingId,
      @Valid @RequestBody AddQualificationResultsRequest request) {
    return workspaceService.addQualificationResults(
        applicationId,
        currentUser(authentication).user().id(),
        sittingId,
        request.results().stream()
            .map(
                result ->
                    new CreateQualificationResultCommand(
                        result.subjectId(), result.grade(), result.principalSubject()))
            .toList());
  }

  @SelfServiceEndpoint
  @PutMapping("/applications/{applicationId}/qualifications/{sittingId}/results/{resultId}")
  public ApplicationWorkspace updateQualificationResult(
      Authentication authentication,
      @PathVariable("applicationId") UUID applicationId,
      @PathVariable("sittingId") UUID sittingId,
      @PathVariable("resultId") UUID resultId,
      @Valid @RequestBody SaveQualificationResultRequest request) {
    return saveQualificationResult(authentication, applicationId, sittingId, resultId, request);
  }

  @SelfServiceEndpoint
  @DeleteMapping("/applications/{applicationId}/qualifications/{sittingId}/results/{resultId}")
  public ApplicationWorkspace deleteQualificationResult(
      Authentication authentication,
      @PathVariable("applicationId") UUID applicationId,
      @PathVariable("sittingId") UUID sittingId,
      @PathVariable("resultId") UUID resultId,
      @RequestParam("expectedVersion") long expectedVersion) {
    return workspaceService.deleteQualificationResult(
        applicationId,
        currentUser(authentication).user().id(),
        sittingId,
        resultId,
        expectedVersion);
  }

  @SelfServiceEndpoint
  @PutMapping("/applications/{applicationId}/programme-choices")
  public ApplicationWorkspace replaceProgrammeChoices(
      Authentication authentication,
      @PathVariable("applicationId") UUID applicationId,
      @Valid @RequestBody ReplaceProgrammeChoicesRequest request) {
    return workspaceService.replaceStructuredProgrammeChoices(
        applicationId,
        currentUser(authentication).user().id(),
        programmeChoiceSelections(request),
        false,
        null);
  }

  @SelfServiceEndpoint
  @PutMapping("/applications/{applicationId}/declaration")
  public ApplicationWorkspace acceptDeclaration(
      Authentication authentication,
      @PathVariable("applicationId") UUID applicationId,
      @Valid @RequestBody AcceptDeclarationRequest request) {
    return workspaceService.acceptDeclaration(
        applicationId,
        currentUser(authentication).user().id(),
        request.accepted(),
        request.declarationVersion());
  }

  @PreAuthorize(
      "hasAnyAuthority('PERM_ADMISSIONS_QUALIFICATION_VERIFY',"
          + " 'PERM_ADMISSIONS_APPLICATION_REVIEW')")
  @DeclaresPermissions({"ADMISSIONS_QUALIFICATION_VERIFY", "ADMISSIONS_APPLICATION_REVIEW"})
  @GetMapping("/verification-queue")
  public VerificationQueue verificationQueue() {
    return workspaceService.verificationQueue();
  }

  @PreAuthorize(
      "hasAnyAuthority('PERM_ADMISSIONS_RESEARCH_QUALIFICATION_VERIFY',"
          + " 'PERM_ADMISSIONS_QUALIFICATION_VERIFY', 'PERM_ADMISSIONS_APPLICATION_REVIEW')")
  @DeclaresPermissions({
    "ADMISSIONS_RESEARCH_QUALIFICATION_VERIFY",
    "ADMISSIONS_QUALIFICATION_VERIFY",
    "ADMISSIONS_APPLICATION_REVIEW"
  })
  @PostMapping("/applications/{applicationId}/qualifications/{sittingId}/decision")
  public QualificationSittingSummary recordQualificationDecision(
      Authentication authentication,
      @PathVariable("applicationId") UUID applicationId,
      @PathVariable("sittingId") UUID sittingId,
      @Valid @RequestBody QualificationDecisionRequest request) {
    var profile = currentUser(authentication);
    workspaceService.requireQualificationVerificationAccess(applicationId, profile);
    UUID actorUserId = profile.user().id();
    QualificationSittingSummary result =
        workspaceService.recordQualificationDecision(
            applicationId,
            sittingId,
            actorUserId,
            request.decision(),
            request.reason(),
            request.expectedVersion());
    rollingWorkflowService.advance(applicationId, actorUserId);
    return result;
  }

  @PreAuthorize(
      "hasAuthority('PERM_ADMISSIONS_APPLICATION_REVIEW') or"
          + " (hasAuthority('PERM_ADMISSIONS_CASE_READ') and"
          + " hasAuthority('PERM_ADMISSIONS_DRAFT_ASSIST'))")
  @DeclaresPermissions({
    "ADMISSIONS_APPLICATION_REVIEW",
    "ADMISSIONS_CASE_READ",
    "ADMISSIONS_DRAFT_ASSIST"
  })
  @GetMapping("/applications/{applicationId}/assisted-entry/programme-options")
  public java.util.List<ApplicantApplicationWorkspaceService.AssistedProgrammeOption>
      assistedProgrammes(@PathVariable UUID applicationId) {
    return workspaceService.assistedProgrammeOptions(applicationId);
  }

  @PreAuthorize(
      "hasAuthority('PERM_ADMISSIONS_APPLICATION_REVIEW') or"
          + " (hasAuthority('PERM_ADMISSIONS_CASE_READ') and"
          + " hasAuthority('PERM_ADMISSIONS_DRAFT_ASSIST'))")
  @DeclaresPermissions({
    "ADMISSIONS_APPLICATION_REVIEW",
    "ADMISSIONS_CASE_READ",
    "ADMISSIONS_DRAFT_ASSIST"
  })
  @PutMapping("/applications/{applicationId}/assisted-entry/profile")
  public ApplicationWorkspace assistProfile(
      Authentication authentication,
      @PathVariable UUID applicationId,
      @Valid @RequestBody AssistedProfile request) {
    return workspaceService.assistProfile(
        applicationId,
        currentUser(authentication).user().id(),
        profileCommand(request.profile(), request.source()),
        request.source());
  }

  @PreAuthorize(
      "hasAuthority('PERM_ADMISSIONS_APPLICATION_REVIEW') or"
          + " (hasAuthority('PERM_ADMISSIONS_CASE_READ') and"
          + " hasAuthority('PERM_ADMISSIONS_DRAFT_ASSIST'))")
  @DeclaresPermissions({
    "ADMISSIONS_APPLICATION_REVIEW",
    "ADMISSIONS_CASE_READ",
    "ADMISSIONS_DRAFT_ASSIST"
  })
  @PostMapping("/applications/{applicationId}/assisted-entry/qualifications")
  public ApplicationWorkspace assistQualification(
      Authentication authentication,
      @PathVariable UUID applicationId,
      @Valid @RequestBody AssistedQualification request) {
    return workspaceService.assistQualification(
        applicationId,
        currentUser(authentication).user().id(),
        request.sittingId(),
        qualificationCommand(request.qualification()),
        request.source());
  }

  public record AssistedProfile(
      @jakarta.validation.constraints.NotNull @Valid SaveOwnProfileRequest profile,
      @jakarta.validation.constraints.NotBlank @jakarta.validation.constraints.Size(min = 10, max = 500) String source) {}

  public record AssistedQualification(
      UUID sittingId,
      @jakarta.validation.constraints.NotNull @Valid SaveQualificationAggregateRequest qualification,
      @jakarta.validation.constraints.NotBlank @jakarta.validation.constraints.Size(min = 10, max = 500) String source) {}

  @PreAuthorize(
      "hasAuthority('PERM_ADMISSIONS_APPLICATION_REVIEW') or"
          + " (hasAuthority('PERM_ADMISSIONS_CASE_READ') and"
          + " hasAuthority('PERM_ADMISSIONS_DRAFT_ASSIST'))")
  @DeclaresPermissions({
    "ADMISSIONS_APPLICATION_REVIEW",
    "ADMISSIONS_CASE_READ",
    "ADMISSIONS_DRAFT_ASSIST"
  })
  @PutMapping("/applications/{applicationId}/programme-choices/staff-amendment")
  public ApplicationWorkspace amendProgrammeChoices(
      Authentication authentication,
      @PathVariable("applicationId") UUID applicationId,
      @Valid @RequestBody ReplaceProgrammeChoicesRequest request) {
    return workspaceService.replaceStructuredProgrammeChoices(
        applicationId,
        currentUser(authentication).user().id(),
        programmeChoiceSelections(request),
        true,
        request.changeReason());
  }

  private ApplicationWorkspace saveNextOfKin(
      Authentication authentication,
      UUID applicationId,
      UUID nextOfKinId,
      SaveNextOfKinRequest request) {
    return workspaceService.saveNextOfKin(
        applicationId,
        currentUser(authentication).user().id(),
        nextOfKinId,
        request.fullName(),
        request.relationshipCode(),
        request.phoneNumber(),
        request.email(),
        request.address(),
        request.primary(),
        request.expectedVersion());
  }

  private ApplicationWorkspace saveEmployment(
      Authentication authentication,
      UUID applicationId,
      UUID employmentId,
      SaveEmploymentRequest request) {
    return workspaceService.saveEmployment(
        applicationId,
        currentUser(authentication).user().id(),
        employmentId,
        request.employerName(),
        request.positionTitle(),
        request.startedOn(),
        request.endedOn(),
        request.current(),
        request.responsibilities(),
        request.expectedVersion());
  }

  private ApplicationWorkspace saveReferee(
      Authentication authentication,
      UUID applicationId,
      UUID refereeId,
      SaveRefereeRequest request) {
    return workspaceService.saveReferee(
        applicationId, currentUser(authentication).user().id(), refereeId, request);
  }

  private ApplicationWorkspace saveQualification(
      Authentication authentication,
      UUID applicationId,
      UUID sittingId,
      SaveQualificationSittingRequest request) {
    return workspaceService.saveQualificationSitting(
        applicationId,
        currentUser(authentication).user().id(),
        sittingId,
        request.level(),
        request.examBodyId(),
        request.institutionName(),
        request.centreNumber(),
        request.candidateNumber(),
        request.yearWritten(),
        request.durationMonths(),
        request.countryId(),
        request.documentId(),
        request.expectedVersion());
  }

  private ApplicationWorkspace saveQualificationAggregate(
      Authentication authentication,
      UUID applicationId,
      UUID sittingId,
      SaveQualificationAggregateRequest request) {
    return workspaceService.saveQualificationAggregate(
        applicationId,
        currentUser(authentication).user().id(),
        sittingId,
        qualificationCommand(request));
  }

  private SaveQualificationAggregateCommand qualificationCommand(
      SaveQualificationAggregateRequest request) {
    return new SaveQualificationAggregateCommand(
        request.level(),
        request.awardTypeCode(),
        request.qualificationName(),
        request.examBodyId(),
        request.institutionName(),
        request.centreNumber(),
        request.candidateNumber(),
        request.yearWritten(),
        request.durationMonths(),
        request.countryId(),
        request.documentId(),
        request.results().stream()
            .map(
                result ->
                    new CreateQualificationResultCommand(
                        result.subjectId(), result.grade(), result.principalSubject()))
            .toList(),
        request.expectedVersion());
  }

  private ApplicationWorkspace saveQualificationResult(
      Authentication authentication,
      UUID applicationId,
      UUID sittingId,
      UUID resultId,
      SaveQualificationResultRequest request) {
    return workspaceService.saveQualificationResult(
        applicationId,
        currentUser(authentication).user().id(),
        sittingId,
        resultId,
        request.subjectId(),
        request.grade(),
        request.principalSubject(),
        request.expectedVersion());
  }

  private CoreCurrentUserProfile currentUser(Authentication authentication) {
    return coreIdentityClient.syncCurrentUser(authentication);
  }

  private java.util.List<ProgrammeChoiceSelection> programmeChoiceSelections(
      ReplaceProgrammeChoicesRequest request) {
    if (request.choices() != null && !request.choices().isEmpty()) {
      return request.choices().stream()
          .map(
              choice -> new ProgrammeChoiceSelection(choice.programmeId(), choice.entryOptionIds()))
          .toList();
    }
    if (request.programmeIds() == null || request.programmeIds().isEmpty()) {
      throw new IllegalArgumentException("At least one structured programme choice is required.");
    }
    return request.programmeIds().stream()
        .map(programmeId -> new ProgrammeChoiceSelection(programmeId, java.util.List.of()))
        .toList();
  }
}
