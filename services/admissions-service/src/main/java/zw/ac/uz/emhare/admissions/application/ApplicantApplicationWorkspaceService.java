package zw.ac.uz.emhare.admissions.application;

import jakarta.transaction.Transactional;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import zw.ac.uz.emhare.admissions.api.model.ApplicantWorkspaceRequests.SaveRefereeRequest;
import zw.ac.uz.emhare.admissions.api.model.QualificationStageRequest;
import zw.ac.uz.emhare.admissions.api.model.SchoolAttendanceRequest;
import zw.ac.uz.emhare.admissions.application.AdmissionsDocumentViews.ApplicationDocumentRegister;
import zw.ac.uz.emhare.admissions.application.ApplicantApplicationWorkspaceViews.ApplicationDocumentVerificationRow;
import zw.ac.uz.emhare.admissions.application.ApplicantApplicationWorkspaceViews.ApplicationSectionSummary;
import zw.ac.uz.emhare.admissions.application.ApplicantApplicationWorkspaceViews.ApplicationSectionVerificationRow;
import zw.ac.uz.emhare.admissions.application.ApplicantApplicationWorkspaceViews.ApplicationWorkspace;
import zw.ac.uz.emhare.admissions.application.ApplicantApplicationWorkspaceViews.EmploymentHistorySummary;
import zw.ac.uz.emhare.admissions.application.ApplicantApplicationWorkspaceViews.NextOfKinSummary;
import zw.ac.uz.emhare.admissions.application.ApplicantApplicationWorkspaceViews.PriorUzDeclarationSummary;
import zw.ac.uz.emhare.admissions.application.ApplicantApplicationWorkspaceViews.ProfessionalAchievementSummary;
import zw.ac.uz.emhare.admissions.application.ApplicantApplicationWorkspaceViews.ProgrammeEntryPreferenceSummary;
import zw.ac.uz.emhare.admissions.application.ApplicantApplicationWorkspaceViews.QualificationResultSummary;
import zw.ac.uz.emhare.admissions.application.ApplicantApplicationWorkspaceViews.QualificationSittingSummary;
import zw.ac.uz.emhare.admissions.application.ApplicantApplicationWorkspaceViews.QualificationSittingVerificationRow;
import zw.ac.uz.emhare.admissions.application.ApplicantApplicationWorkspaceViews.RefereeSummary;
import zw.ac.uz.emhare.admissions.application.ApplicantApplicationWorkspaceViews.ReferenceOption;
import zw.ac.uz.emhare.admissions.application.ApplicantApplicationWorkspaceViews.SchoolAttendanceSummary;
import zw.ac.uz.emhare.admissions.application.ApplicantApplicationWorkspaceViews.VerificationQueue;
import zw.ac.uz.emhare.admissions.application.command.*;
import zw.ac.uz.emhare.admissions.domain.model.AdmissionSubject;
import zw.ac.uz.emhare.admissions.domain.model.Applicant;
import zw.ac.uz.emhare.admissions.domain.model.ApplicantCategoryCode;
import zw.ac.uz.emhare.admissions.domain.model.ApplicantEmploymentHistory;
import zw.ac.uz.emhare.admissions.domain.model.ApplicantNextOfKin;
import zw.ac.uz.emhare.admissions.domain.model.ApplicantQualificationResult;
import zw.ac.uz.emhare.admissions.domain.model.ApplicantQualificationSitting;
import zw.ac.uz.emhare.admissions.domain.model.ApplicantReferee;
import zw.ac.uz.emhare.admissions.domain.model.ApplicantRefereeInvitation;
import zw.ac.uz.emhare.admissions.domain.model.ApplicantSchoolAttendance;
import zw.ac.uz.emhare.admissions.domain.model.Application;
import zw.ac.uz.emhare.admissions.domain.model.ApplicationPriorUzDeclaration;
import zw.ac.uz.emhare.admissions.domain.model.ApplicationProfessionalAchievement;
import zw.ac.uz.emhare.admissions.domain.model.ApplicationProgrammeChoice;
import zw.ac.uz.emhare.admissions.domain.model.ApplicationProgrammeEntryOptionSelection;
import zw.ac.uz.emhare.admissions.domain.model.ApplicationRefereeNomination;
import zw.ac.uz.emhare.admissions.domain.model.ApplicationSection;
import zw.ac.uz.emhare.admissions.domain.model.ApplicationSectionStatus;
import zw.ac.uz.emhare.admissions.domain.model.ApplicationStatus;
import zw.ac.uz.emhare.admissions.domain.model.ApplicationStatusEvent;
import zw.ac.uz.emhare.admissions.domain.model.ApplicationType;
import zw.ac.uz.emhare.admissions.domain.model.ApplicationTypeDocumentRequirement;
import zw.ac.uz.emhare.admissions.domain.model.ApplicationTypeSection;
import zw.ac.uz.emhare.admissions.domain.model.ExamBody;
import zw.ac.uz.emhare.admissions.domain.model.ProgrammeChoiceSelection;
import zw.ac.uz.emhare.admissions.domain.model.ProgrammeSelectionSnapshot;
import zw.ac.uz.emhare.admissions.domain.model.QualificationAwardType;
import zw.ac.uz.emhare.admissions.domain.model.QualificationLevel;
import zw.ac.uz.emhare.admissions.domain.model.QualificationResultStatus;
import zw.ac.uz.emhare.admissions.domain.model.SubjectLevel;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.AdmissionSubjectRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ApplicantEmploymentHistoryRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ApplicantIdentityNameCorrectionRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ApplicantNextOfKinRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ApplicantQualificationResultRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ApplicantQualificationSittingRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ApplicantRefereeRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ApplicantRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ApplicantSchoolAttendanceRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ApplicationPaymentReferenceRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ApplicationPriorUzDeclarationRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ApplicationProfessionalAchievementRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ApplicationProgrammeChoiceRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ApplicationProgrammeEntryOptionSelectionRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ApplicationProgrammeOptionSnapshotRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ApplicationRefereeNominationRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ApplicationRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ApplicationSectionRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ApplicationStatusEventRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ApplicationTypeDocumentRequirementRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ApplicationTypeSectionRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ExamBodyRepository;
import zw.ac.uz.emhare.admissions.integration.DocumentsReportingClient;

/** Owns application progress, applicant capture and completeness gates. @author Tinashe K */
@Service
public class ApplicantApplicationWorkspaceService {

  public static final String CURRENT_DECLARATION_VERSION = "2026.1";

  private final ApplicationRepository applicationRepository;
  private final ApplicantRepository applicantRepository;
  private final ApplicationPaymentReferenceRepository paymentReferenceRepository;
  private final ApplicationProgrammeChoiceRepository programmeChoiceRepository;
  private final ApplicationTypeSectionRepository sectionDefinitionRepository;
  private final ApplicationSectionRepository sectionRepository;
  private final ApplicationTypeDocumentRequirementRepository documentRequirementRepository;
  private final ApplicantNextOfKinRepository nextOfKinRepository;
  private final ApplicantEmploymentHistoryRepository employmentRepository;
  private final ApplicantIdentityNameCorrectionRepository identityNameCorrectionRepository;
  private final ApplicantRefereeRepository refereeRepository;
  private final ApplicationRefereeNominationRepository refereeNominationRepository;
  private final ApplicationPriorUzDeclarationRepository priorUzDeclarationRepository;
  private final ApplicationProfessionalAchievementRepository professionalAchievementRepository;
  private final ApplicantRefereeInvitationService refereeInvitationService;
  private final ApplicantQualificationSittingRepository qualificationSittingRepository;
  private final ApplicantQualificationResultRepository qualificationResultRepository;
  private final ExamBodyRepository examBodyRepository;
  private final AdmissionSubjectRepository subjectRepository;
  private final AdmissionsDocumentService documentService;
  private final ApplicationPaymentSubmissionReadinessService paymentSubmissionReadinessService;
  private final QualificationEligibilityService qualificationEligibilityService;
  private final DocumentsReportingClient documentsReportingClient;
  private final ApplicationProgrammeOptionSnapshotRepository programmeOptionSnapshotRepository;
  private final ApplicationProgrammeEntryOptionSelectionRepository entryOptionSelectionRepository;
  private final AdmissionsApplicationWorkflowProgressService workflowProgressService;
  private final Clock clock;
  private final tools.jackson.databind.ObjectMapper objectMapper;

  private final ApplicantSchoolAttendanceRepository schools;
  private final ApplicationStatusEventRepository caseEvents;

  public ApplicantApplicationWorkspaceService(
      ApplicantSchoolAttendanceRepository schools,
      ApplicationStatusEventRepository caseEvents,
      ApplicationRepository applicationRepository,
      ApplicantRepository applicantRepository,
      ApplicationPaymentReferenceRepository paymentReferenceRepository,
      ApplicationProgrammeChoiceRepository programmeChoiceRepository,
      ApplicationTypeSectionRepository sectionDefinitionRepository,
      ApplicationSectionRepository sectionRepository,
      ApplicationTypeDocumentRequirementRepository documentRequirementRepository,
      ApplicantNextOfKinRepository nextOfKinRepository,
      ApplicantEmploymentHistoryRepository employmentRepository,
      ApplicantIdentityNameCorrectionRepository identityNameCorrectionRepository,
      ApplicantRefereeRepository refereeRepository,
      ApplicationRefereeNominationRepository refereeNominationRepository,
      ApplicationPriorUzDeclarationRepository priorUzDeclarationRepository,
      ApplicationProfessionalAchievementRepository professionalAchievementRepository,
      ApplicantRefereeInvitationService refereeInvitationService,
      ApplicantQualificationSittingRepository qualificationSittingRepository,
      ApplicantQualificationResultRepository qualificationResultRepository,
      ExamBodyRepository examBodyRepository,
      AdmissionSubjectRepository subjectRepository,
      AdmissionsDocumentService documentService,
      ApplicationPaymentSubmissionReadinessService paymentSubmissionReadinessService,
      QualificationEligibilityService qualificationEligibilityService,
      DocumentsReportingClient documentsReportingClient,
      ApplicationProgrammeOptionSnapshotRepository programmeOptionSnapshotRepository,
      ApplicationProgrammeEntryOptionSelectionRepository entryOptionSelectionRepository,
      AdmissionsApplicationWorkflowProgressService workflowProgressService,
      Clock clock,
      tools.jackson.databind.ObjectMapper objectMapper) {
    this.schools = schools;
    this.caseEvents = caseEvents;
    this.applicationRepository = applicationRepository;
    this.applicantRepository = applicantRepository;
    this.paymentReferenceRepository = paymentReferenceRepository;
    this.programmeChoiceRepository = programmeChoiceRepository;
    this.sectionDefinitionRepository = sectionDefinitionRepository;
    this.sectionRepository = sectionRepository;
    this.documentRequirementRepository = documentRequirementRepository;
    this.nextOfKinRepository = nextOfKinRepository;
    this.employmentRepository = employmentRepository;
    this.identityNameCorrectionRepository = identityNameCorrectionRepository;
    this.refereeRepository = refereeRepository;
    this.refereeNominationRepository = refereeNominationRepository;
    this.priorUzDeclarationRepository = priorUzDeclarationRepository;
    this.professionalAchievementRepository = professionalAchievementRepository;
    this.refereeInvitationService = refereeInvitationService;
    this.qualificationSittingRepository = qualificationSittingRepository;
    this.qualificationResultRepository = qualificationResultRepository;
    this.examBodyRepository = examBodyRepository;
    this.subjectRepository = subjectRepository;
    this.documentService = documentService;
    this.paymentSubmissionReadinessService = paymentSubmissionReadinessService;
    this.qualificationEligibilityService = qualificationEligibilityService;
    this.documentsReportingClient = documentsReportingClient;
    this.programmeOptionSnapshotRepository = programmeOptionSnapshotRepository;
    this.entryOptionSelectionRepository = entryOptionSelectionRepository;
    this.workflowProgressService = workflowProgressService;
    this.clock = clock;
    this.objectMapper = objectMapper;
  }

  @Transactional
  public void initializeSections(Application application) {
    if (!sectionRepository
        .findAllByApplicationIdAndDeletedAtIsNullOrderBySortOrderAsc(application.getId())
        .isEmpty()) {
      return;
    }
    List<ApplicationTypeSection> definitions = ensureDefinitions(application.getApplicationType());
    boolean documentsRequired =
        documentRequirementRepository
            .findAllByApplicationTypeIdAndActiveTrueAndDeletedAtIsNullOrderBySortOrderAscRequirementCodeAsc(
                application.getApplicationType().getId())
            .stream()
            .anyMatch(ApplicationTypeDocumentRequirement::isRequired);
    List<ApplicationSection> sections =
        definitions.stream()
            .map(
                definition ->
                    new ApplicationSection(
                        application,
                        definition,
                        switch (definition.getSectionCode()) {
                          case "DOCUMENTS" -> documentsRequired;
                          case "PAYMENT" -> application.isPaymentRequired();
                          default -> definition.isRequired();
                        }))
            .toList();
    sectionRepository.saveAllAndFlush(sections);
    refreshSectionProgress(application);
  }

  @Transactional
  public ApplicationWorkspace applicantWorkspace(UUID applicationId, UUID applicantUserId) {
    Application application = requireOwnedApplication(applicationId, applicantUserId);
    return workspace(application);
  }

  @Transactional
  public ApplicationWorkspace staffWorkspace(UUID applicationId) {
    return workspace(requireApplication(applicationId), true);
  }

  @Transactional
  public ApplicationWorkspace saveOwnProfile(
      UUID applicationId, UUID applicantUserId, UpdateApplicantProfileCommand command) {
    var draft = requireOwnedDraft(applicationId, applicantUserId);
    if (!draft.getOfficialFirstName().equals(command.firstName())
        || !draft.getOfficialLastName().equals(command.lastName())) {
      throw new IllegalStateException(
          "First and last names must match the registered application name.");
    }
    return saveDraftProfile(draft, command);
  }

  @Transactional
  public ApplicationWorkspace assistProfile(
      UUID applicationId, UUID actor, UpdateApplicantProfileCommand command, String source) {
    var draft = assistedDraft(applicationId, actor, "profile", source);
    return saveDraftProfile(draft, command);
  }

  private ApplicationWorkspace saveDraftProfile(
      Application application, UpdateApplicantProfileCommand command) {
    Applicant applicant = application.getApplicant();
    String requestedCategory = ApplicantCategoryCode.normalize(command.applicantCategoryCode());
    if (!requestedCategory.equals(applicant.getApplicantCategoryCode())) {
      throw new IllegalStateException(
          "Applicant category cannot change after an application draft has been created because fee"
              + " and evidence rules are already snapshotted.");
    }
    boolean local = requestedCategory.equals("LOCAL");
    String number = local ? command.nationalIdNumber() : command.passportNumber();
    if (number == null || number.replaceAll("[-\\s]", "").isEmpty())
      throw new IllegalArgumentException(
          local ? "National ID number is required." : "Passport number is required.");
    String formatted = local ? Applicant.formatNationalId(number) : number.trim();
    if (applicantRepository.identityInUse(applicant.getId(), formatted))
      throw new IllegalStateException(
          "This identity number is already linked to another applicant account.");
    applicant.correctProfile(command.toProfileCorrection());
    application.synchronizeOfficialName(
        applicant.getFirstName(), applicant.getMiddleNames(), applicant.getLastName());
    applicantRepository.saveAndFlush(applicant);
    invalidateDeclaration(application);
    return workspace(application);
  }

  @Transactional
  public ApplicationWorkspace saveNextOfKin(
      UUID applicationId,
      UUID applicantUserId,
      UUID nextOfKinId,
      String fullName,
      String relationshipCode,
      String phoneNumber,
      String email,
      String address,
      boolean primary,
      long expectedVersion) {
    Application application = requireOwnedDraft(applicationId, applicantUserId);
    Applicant applicant = application.getApplicant();
    if (primary) {
      nextOfKinRepository
          .findAllByApplicantIdAndDeletedAtIsNullOrderByPrimaryDescFullNameAsc(applicant.getId())
          .stream()
          .filter(ApplicantNextOfKin::isPrimary)
          .filter(existing -> nextOfKinId == null || !existing.getId().equals(nextOfKinId))
          .forEach(
              existing ->
                  existing.update(
                      existing.getFullName(),
                      existing.getRelationshipCode(),
                      existing.getPhoneNumber(),
                      existing.getEmail(),
                      existing.getAddress(),
                      false));
    }
    ApplicantNextOfKin nextOfKin;
    if (nextOfKinId == null) {
      nextOfKin =
          new ApplicantNextOfKin(
              applicant, fullName, relationshipCode, phoneNumber, email, address, primary);
    } else {
      nextOfKin =
          nextOfKinRepository
              .findByIdAndApplicantIdAndDeletedAtIsNull(nextOfKinId, applicant.getId())
              .orElseThrow(() -> new IllegalArgumentException("Next-of-kin record was not found."));
      assertVersion(nextOfKin.getVersion(), expectedVersion, "Next-of-kin record");
      nextOfKin.update(fullName, relationshipCode, phoneNumber, email, address, primary);
    }
    nextOfKinRepository.saveAndFlush(nextOfKin);
    invalidateDeclaration(application);
    return workspace(application);
  }

  @Transactional
  public ApplicationWorkspace deleteNextOfKin(
      UUID applicationId, UUID applicantUserId, UUID nextOfKinId, long expectedVersion) {
    Application application = requireOwnedDraft(applicationId, applicantUserId);
    ApplicantNextOfKin nextOfKin =
        nextOfKinRepository
            .findByIdAndApplicantIdAndDeletedAtIsNull(
                nextOfKinId, application.getApplicant().getId())
            .orElseThrow(() -> new IllegalArgumentException("Next-of-kin record was not found."));
    assertVersion(nextOfKin.getVersion(), expectedVersion, "Next-of-kin record");
    nextOfKin.markDeleted(applicantUserId);
    invalidateDeclaration(application);
    return workspace(application);
  }

  @Transactional
  public SchoolAttendanceSummary saveSchool(
      UUID applicationId, UUID userId, UUID schoolId, SchoolAttendanceRequest input) {
    Application draft = requireOwnedDraft(applicationId, userId);
    var school =
        schoolId == null
            ? new ApplicantSchoolAttendance(draft)
            : requireSchool(applicationId, schoolId);
    school.update(
        input.schoolName(),
        input.countryCode(),
        input.startedOn(),
        input.endedOn(),
        input.expectedVersion());
    invalidateDeclaration(draft);
    return SchoolAttendanceSummary.from(schools.saveAndFlush(school));
  }

  @Transactional
  public void removeSchool(UUID applicationId, UUID userId, UUID schoolId, long expectedVersion) {
    Application draft = requireOwnedDraft(applicationId, userId);
    var school = requireSchool(applicationId, schoolId);
    school.requireVersion(expectedVersion);
    school.markDeleted(userId);
    invalidateDeclaration(draft);
  }

  private ApplicantSchoolAttendance requireSchool(UUID applicationId, UUID schoolId) {
    return schools
        .findByIdAndApplicationId(schoolId, applicationId)
        .orElseThrow(
            () ->
                new IllegalArgumentException(
                    "School attendance was not found on this application."));
  }

  @Transactional
  public ApplicationWorkspace saveEmployment(
      UUID applicationId,
      UUID applicantUserId,
      UUID employmentId,
      String employerName,
      String positionTitle,
      java.time.LocalDate startedOn,
      java.time.LocalDate endedOn,
      boolean current,
      String responsibilities,
      long expectedVersion) {
    Application application = requireOwnedDraft(applicationId, applicantUserId);
    ApplicantEmploymentHistory employment;
    if (employmentId == null) {
      employment =
          new ApplicantEmploymentHistory(
              application.getApplicant(),
              employerName,
              positionTitle,
              startedOn,
              endedOn,
              current,
              responsibilities);
    } else {
      employment =
          employmentRepository
              .findByIdAndApplicantIdAndDeletedAtIsNull(
                  employmentId, application.getApplicant().getId())
              .orElseThrow(() -> new IllegalArgumentException("Employment record was not found."));
      assertVersion(employment.getVersion(), expectedVersion, "Employment record");
      employment.update(employerName, positionTitle, startedOn, endedOn, current, responsibilities);
    }
    employmentRepository.saveAndFlush(employment);
    invalidateDeclaration(application);
    return workspace(application);
  }

  @Transactional
  public ApplicationWorkspace deleteEmployment(
      UUID applicationId, UUID applicantUserId, UUID employmentId, long expectedVersion) {
    Application application = requireOwnedDraft(applicationId, applicantUserId);
    ApplicantEmploymentHistory employment =
        employmentRepository
            .findByIdAndApplicantIdAndDeletedAtIsNull(
                employmentId, application.getApplicant().getId())
            .orElseThrow(() -> new IllegalArgumentException("Employment record was not found."));
    assertVersion(employment.getVersion(), expectedVersion, "Employment record");
    employment.markDeleted(applicantUserId);
    invalidateDeclaration(application);
    return workspace(application);
  }

  @Transactional
  public ApplicationWorkspace saveReferee(
      UUID applicationId, UUID applicantUserId, UUID refereeId, SaveRefereeRequest request) {
    Application application = lockOwnedDraft(applicationId, applicantUserId);
    ApplicantReferee referee;
    if (refereeId == null) {
      referee = new ApplicantReferee(application.getApplicant());
    } else {
      referee =
          refereeRepository
              .findByIdAndApplicantIdAndDeletedAtIsNull(
                  refereeId, application.getApplicant().getId())
              .orElseThrow(() -> new IllegalArgumentException("Referee record was not found."));
      assertVersion(referee.getVersion(), request.expectedVersion(), "Referee record");
    }
    String previousEmail = referee.getEmail();
    assertUniqueNominationContacts(applicationId, refereeId, request);
    referee.update(
        request.fullName(),
        request.title(),
        request.organisation(),
        request.positionTitle(),
        request.email(),
        request.phoneNumber(),
        request.workPhoneNumber(),
        request.postalAddress());
    refereeRepository.saveAndFlush(referee);
    var currentNomination =
        refereeNominationRepository.findByApplicationIdAndRefereeIdAndCurrentTrueAndDeletedAtIsNull(
            applicationId, referee.getId());
    ApplicationRefereeNomination nomination =
        currentNomination
            .map(
                existing -> {
                  existing.update(
                      request.organisation(),
                      request.positionTitle(),
                      request.expertise(),
                      request.relationshipToApplicant());
                  return existing;
                })
            .orElseGet(
                () ->
                    new ApplicationRefereeNomination(
                        application,
                        referee,
                        request.organisation(),
                        request.positionTitle(),
                        request.expertise(),
                        request.relationshipToApplicant()));
    refereeNominationRepository.saveAndFlush(nomination);
    if (currentNomination.isEmpty() || !referee.getEmail().equalsIgnoreCase(previousEmail)) {
      refereeInvitationService.issueInvitation(application, referee, nomination);
    }
    invalidateDeclaration(application);
    return workspace(application);
  }

  @Transactional
  public ApplicationWorkspace savePriorUzDeclaration(
      UUID applicationId,
      UUID applicantUserId,
      boolean previouslyStudiedAtUz,
      String registrationNumber,
      java.time.LocalDate enrolmentStartedOn,
      java.time.LocalDate enrolmentEndedOn,
      Boolean previouslyAcceptedOffer,
      Boolean previouslyTookUpPlace) {
    Application application = requireOwnedDraft(applicationId, applicantUserId);
    ApplicationPriorUzDeclaration declaration =
        priorUzDeclarationRepository
            .findByApplicationIdAndDeletedAtIsNull(applicationId)
            .orElseGet(
                () ->
                    new ApplicationPriorUzDeclaration(
                        application,
                        previouslyStudiedAtUz,
                        registrationNumber,
                        enrolmentStartedOn,
                        enrolmentEndedOn,
                        previouslyAcceptedOffer,
                        previouslyTookUpPlace));
    declaration.update(
        previouslyStudiedAtUz,
        registrationNumber,
        enrolmentStartedOn,
        enrolmentEndedOn,
        previouslyAcceptedOffer,
        previouslyTookUpPlace);
    priorUzDeclarationRepository.saveAndFlush(declaration);
    invalidateDeclaration(application);
    return workspace(application);
  }

  @Transactional
  public ApplicationWorkspace replaceProfessionalAchievements(
      UUID applicationId,
      UUID applicantUserId,
      boolean declaredNone,
      List<ProfessionalAchievementInput> inputs) {
    Application application = requireOwnedDraft(applicationId, applicantUserId);
    List<ProfessionalAchievementInput> safeInputs = inputs == null ? List.of() : inputs;
    if (declaredNone && !safeInputs.isEmpty()) {
      throw new IllegalArgumentException(
          "Professional achievements cannot be supplied when none are declared.");
    }
    if (!declaredNone && safeInputs.isEmpty()) {
      throw new IllegalArgumentException(
          "Add a professional achievement or explicitly declare none.");
    }
    professionalAchievementRepository
        .findAllByApplicationIdAndDeletedAtIsNullOrderByCreatedAtAsc(applicationId)
        .forEach(achievement -> achievement.markDeleted(applicantUserId));
    if (!safeInputs.isEmpty()) {
      professionalAchievementRepository.saveAllAndFlush(
          safeInputs.stream()
              .map(
                  input ->
                      new ApplicationProfessionalAchievement(
                          application,
                          professionalAchievementType(input.type()),
                          input.title(),
                          input.organisation(),
                          input.achievedOn(),
                          input.description()))
              .toList());
    }
    application.recordProfessionalAchievementsDeclaredNone(declaredNone);
    applicationRepository.save(application);
    return workspace(application);
  }

  @Transactional
  public ApplicationWorkspace resendRefereeInvitation(
      UUID applicationId, UUID applicantUserId, UUID refereeId, long expectedVersion) {
    Application application = lockOwnedDraft(applicationId, applicantUserId);
    ApplicantReferee referee =
        refereeRepository
            .findByIdAndApplicantIdAndDeletedAtIsNull(refereeId, application.getApplicant().getId())
            .orElseThrow(() -> new IllegalArgumentException("Referee record was not found."));
    assertVersion(referee.getVersion(), expectedVersion, "Referee record");
    ApplicationRefereeNomination nomination =
        refereeNominationRepository
            .findByApplicationIdAndRefereeIdAndCurrentTrueAndDeletedAtIsNull(
                applicationId, refereeId)
            .orElseThrow(
                () ->
                    new IllegalArgumentException("Referee is not nominated for this application."));
    refereeInvitationService.issueInvitation(application, referee, nomination);
    return workspace(application);
  }

  @Transactional
  public ApplicationWorkspace deleteReferee(
      UUID applicationId, UUID applicantUserId, UUID refereeId, long expectedVersion) {
    Application application = lockOwnedDraft(applicationId, applicantUserId);
    ApplicantReferee referee =
        refereeRepository
            .findByIdAndApplicantIdAndDeletedAtIsNull(refereeId, application.getApplicant().getId())
            .orElseThrow(() -> new IllegalArgumentException("Referee record was not found."));
    assertVersion(referee.getVersion(), expectedVersion, "Referee record");
    refereeInvitationService.revokeInvitations(applicationId, refereeId);
    refereeNominationRepository
        .findByApplicationIdAndRefereeIdAndCurrentTrueAndDeletedAtIsNull(applicationId, refereeId)
        .ifPresent(nomination -> nomination.withdraw(applicantUserId));
    invalidateDeclaration(application);
    return workspace(application);
  }

  @Transactional
  public ApplicationWorkspace saveQualificationSitting(
      UUID applicationId,
      UUID applicantUserId,
      UUID sittingId,
      String levelCode,
      UUID examBodyId,
      String institutionName,
      String centreNumber,
      String candidateNumber,
      Integer yearWritten,
      Integer durationMonths,
      UUID countryId,
      UUID documentId,
      long expectedVersion) {
    Application application = requireOwnedDraft(applicationId, applicantUserId);
    QualificationLevel level = qualificationLevel(levelCode);
    ExamBody examBody =
        examBodyId == null
            ? null
            : examBodyRepository
                .findById(examBodyId)
                .filter(value -> value.isActive() && !value.isDeleted())
                .orElseThrow(() -> new IllegalArgumentException("Exam body was not found."));
    if ((level == QualificationLevel.O_LEVEL || level == QualificationLevel.A_LEVEL)
        && examBody == null) {
      throw new IllegalArgumentException(
          "Exam body is required for O Level and A Level qualifications.");
    }
    ApplicantQualificationSitting sitting;
    if (sittingId == null) {
      sitting =
          new ApplicantQualificationSitting(
              application,
              level,
              examBody,
              institutionName,
              centreNumber,
              candidateNumber,
              yearWritten,
              countryId,
              documentId);
      sitting.update(
          examBody,
          institutionName,
          centreNumber,
          candidateNumber,
          yearWritten,
          countryId,
          documentId,
          durationMonths);
    } else {
      sitting =
          qualificationSittingRepository
              .findByIdAndApplicationIdAndDeletedAtIsNull(sittingId, applicationId)
              .orElseThrow(
                  () -> new IllegalArgumentException("Qualification sitting was not found."));
      assertVersion(sitting.getVersion(), expectedVersion, "Qualification sitting");
      if (sitting.getLevel() != level) {
        throw new IllegalArgumentException(
            "Qualification level cannot change after the sitting is created.");
      }
      sitting.update(
          examBody,
          institutionName,
          centreNumber,
          candidateNumber,
          yearWritten,
          countryId,
          documentId,
          durationMonths);
    }
    qualificationSittingRepository.saveAndFlush(sitting);
    invalidateDeclaration(application);
    return workspace(application);
  }

  @Transactional
  public ApplicationWorkspace saveQualificationAggregate(
      UUID applicationId,
      UUID applicantUserId,
      UUID sittingId,
      SaveQualificationAggregateCommand command) {
    return saveDraftQualification(
        requireOwnedDraft(applicationId, applicantUserId), applicantUserId, sittingId, command);
  }

  @Transactional
  public ApplicationWorkspace assistQualification(
      UUID applicationId,
      UUID actor,
      UUID sittingId,
      SaveQualificationAggregateCommand command,
      String source) {
    var draft = assistedDraft(applicationId, actor, "qualification", source);
    return saveDraftQualification(draft, actor, sittingId, command);
  }

  @Transactional
  public ApplicationWorkspace saveQualificationStage(
      UUID applicationId, UUID userId, QualificationStageRequest request) {
    var draft = lockOwnedDraft(applicationId, userId);
    if (draft.getEntryType() == null) throw new IllegalArgumentException("No entry type selected.");
    var level = request.level();
    draft.getEntryType().requireAllowed(level);
    boolean ordinary = level == QualificationLevel.O_LEVEL;
    var existing =
        qualificationSittingRepository
            .findAllByApplicationIdAndDeletedAtIsNullOrderByYearWrittenDesc(applicationId)
            .stream()
            .filter(item -> (item.getLevel() == QualificationLevel.O_LEVEL) == ordinary)
            .toList();
    var versions =
        existing.stream()
            .collect(
                Collectors.toMap(
                    ApplicantQualificationSitting::getId,
                    ApplicantQualificationSitting::getVersion));
    if (!versions.equals(request.versions())
        || existing.isEmpty() != (request.schoolId() == null)
        || existing.stream()
            .anyMatch(item -> !request.schoolId().equals(item.getSchoolAttendanceId()))) {
      throw new IllegalStateException("Qualifications changed. Refresh before retrying.");
    }
    var groups = stageGroups(request);
    validateQualificationEvidence(draft, level, awardCode(request), request.documentId());
    var school = saveSchool(applicationId, userId, request.schoolId(), request.school());
    var remaining = new ArrayList<>(existing);
    for (var group : groups.entrySet()) {
      var key = group.getKey();
      var previous =
          existing.stream()
              .filter(
                  item ->
                      item.getLevel() == level
                          && java.util.Objects.equals(item.getYearWritten(), key.year())
                          && java.util.Objects.equals(
                              item.getExamBody() == null ? null : item.getExamBody().getId(),
                              key.body()))
              .findFirst()
              .orElse(null);
      remaining.remove(previous);
      var command =
          new SaveQualificationAggregateCommand(
              level.name(),
              awardCode(request),
              request.qualificationName(),
              key.body(),
              school.schoolName(),
              null,
              null,
              key.year(),
              request.durationMonths(),
              request.countryId(),
              request.documentId(),
              group.getValue(),
              previous == null ? 0 : previous.getVersion());
      var saved =
          persistQualification(
              draft, userId, previous == null ? null : previous.getId(), command, school.id());
      if (request.awardTypeCode() != null && !request.results().isEmpty()) {
        qualificationResultRepository.saveAllAndFlush(
            request.results().stream()
                .map(
                    row ->
                        ApplicantQualificationResult.awardSubject(
                            saved,
                            requireExamBody(level, row.examBodyId()),
                            row.yearWritten(),
                            row.subjectName(),
                            row.grade()))
                .toList());
      }
    }
    for (var obsolete : remaining) {
      if (obsolete.getVerificationStatus() == QualificationResultStatus.VERIFIED)
        throw new IllegalStateException("A verified qualification cannot be replaced.");
      qualificationResultRepository
          .findAllByQualificationSittingIdAndDeletedAtIsNullOrderBySubjectNameSnapshotAsc(
              obsolete.getId())
          .forEach(result -> result.markDeleted(userId));
      obsolete.markDeleted(userId);
    }
    return workspace(draft);
  }

  private record ExamSession(UUID body, Integer year) {}

  private String awardCode(QualificationStageRequest request) {
    return request.awardTypeCode() == null ? null : request.awardTypeCode().name();
  }

  private Map<ExamSession, List<CreateQualificationResultCommand>> stageGroups(
      QualificationStageRequest request) {
    if (request.level() != QualificationLevel.O_LEVEL
        && request.level() != QualificationLevel.A_LEVEL) {
      if (request.awardTypeCode() == null)
        throw new IllegalArgumentException("Choose the qualification awarded.");
      return Map.of(new ExamSession(null, request.yearWritten()), List.of());
    }
    if (request.results().isEmpty()
        || request.awardTypeCode() != null
        || request.results().stream().anyMatch(row -> row.subjectId() == null))
      throw new IllegalArgumentException("Enter subject results for this level.");
    var groups = new LinkedHashMap<ExamSession, List<CreateQualificationResultCommand>>();
    request.results().stream()
        .sorted(java.util.Comparator.comparing(QualificationStageRequest.SubjectRow::yearWritten))
        .forEach(
            row ->
                groups
                    .computeIfAbsent(
                        new ExamSession(row.examBodyId(), row.yearWritten()),
                        key -> new ArrayList<>())
                    .add(
                        new CreateQualificationResultCommand(
                            row.subjectId(),
                            row.grade(),
                            request.level() == QualificationLevel.A_LEVEL)));
    return groups;
  }

  private ApplicationWorkspace saveDraftQualification(
      Application application,
      UUID actor,
      UUID sittingId,
      SaveQualificationAggregateCommand command) {
    persistQualification(application, actor, sittingId, command, null);
    invalidateDeclaration(application);
    return workspace(application);
  }

  private ApplicantQualificationSitting persistQualification(
      Application application,
      UUID actor,
      UUID sittingId,
      SaveQualificationAggregateCommand command,
      UUID schoolId) {
    UUID applicationId = application.getId();
    QualificationLevel level = qualificationLevel(command.level());
    List<CreateQualificationResultCommand> resultCommands =
        command.results() == null ? List.of() : List.copyOf(command.results());
    boolean schoolQualification =
        level == QualificationLevel.O_LEVEL || level == QualificationLevel.A_LEVEL;
    if (schoolQualification && resultCommands.isEmpty()) {
      throw new IllegalArgumentException(
          "O Level and A Level qualifications require at least one subject result.");
    }
    if (!schoolQualification && !resultCommands.isEmpty()) {
      throw new IllegalArgumentException(
          "Subject results apply only to O Level and A Level qualifications.");
    }
    if (command.documentId() == null) {
      throw new IllegalArgumentException("Qualification evidence is required.");
    }
    if (schoolQualification) {
      if (schoolId == null) requireSchoolQualificationMetadata(command);
    } else {
      requireNonSchoolAwardMetadata(command);
    }
    if (schoolId == null)
      validateQualificationEvidence(
          application, level, command.awardTypeCode(), command.documentId());

    ExamBody examBody = requireExamBody(level, command.examBodyId());
    QualificationAwardType awardType = normalizeAwardType(level, command.awardTypeCode());
    ApplicantQualificationSitting sitting;
    if (sittingId == null) {
      sitting =
          new ApplicantQualificationSitting(
              application,
              level,
              examBody,
              command.institutionName(),
              command.centreNumber(),
              command.candidateNumber(),
              command.yearWritten(),
              command.countryId(),
              command.documentId());
    } else {
      sitting =
          qualificationSittingRepository
              .findByIdAndApplicationIdAndDeletedAtIsNull(sittingId, applicationId)
              .orElseThrow(
                  () -> new IllegalArgumentException("Qualification sitting was not found."));
      assertVersion(sitting.getVersion(), command.expectedVersion(), "Qualification sitting");
      if (sitting.getLevel() != level) {
        throw new IllegalArgumentException(
            "Qualification level cannot change after the sitting is created.");
      }
      qualificationResultRepository
          .findAllByQualificationSittingIdAndDeletedAtIsNullOrderBySubjectNameSnapshotAsc(sittingId)
          .forEach(result -> result.markDeleted(actor));
    }
    sitting.update(
        examBody,
        command.institutionName(),
        command.centreNumber(),
        command.candidateNumber(),
        command.yearWritten(),
        command.countryId(),
        command.documentId(),
        command.durationMonths());
    if (schoolId != null) {
      sitting.linkAttendance(schoolId);
      resultCommands.forEach(
          row -> qualificationEligibilityService.requirePassingGrade(sitting, row.grade()));
    }
    sitting.updateAwardDetails(awardType, command.qualificationName());
    ApplicantQualificationSitting savedSitting =
        qualificationSittingRepository.saveAndFlush(sitting);
    if (schoolQualification) {
      qualificationResultRepository.saveAllAndFlush(
          createQualificationResults(savedSitting, resultCommands));
    }
    return savedSitting;
  }

  private ExamBody requireExamBody(QualificationLevel level, UUID examBodyId) {
    ExamBody examBody =
        examBodyId == null
            ? null
            : examBodyRepository
                .findById(examBodyId)
                .filter(value -> value.isActive() && !value.isDeleted())
                .orElseThrow(() -> new IllegalArgumentException("Exam body was not found."));
    if ((level == QualificationLevel.O_LEVEL || level == QualificationLevel.A_LEVEL)
        && examBody == null) {
      throw new IllegalArgumentException(
          "Exam body is required for O Level and A Level qualifications.");
    }
    return examBody;
  }

  private void requireNonSchoolAwardMetadata(SaveQualificationAggregateCommand command) {
    if (command.qualificationName() == null || command.qualificationName().isBlank()) {
      throw new IllegalArgumentException("Qualification title is required.");
    }
    if (command.institutionName() == null || command.institutionName().isBlank()) {
      throw new IllegalArgumentException("Awarding institution is required.");
    }
    if (command.countryId() == null) {
      throw new IllegalArgumentException("Awarding country is required.");
    }
    if (command.yearWritten() == null) {
      throw new IllegalArgumentException("Award year is required.");
    }
    if (command.durationMonths() == null) {
      throw new IllegalArgumentException("Qualification duration in months is required.");
    }
  }

  private void requireSchoolQualificationMetadata(SaveQualificationAggregateCommand command) {
    if (command.institutionName() == null || command.institutionName().isBlank()) {
      throw new IllegalArgumentException("School or institution is required.");
    }
    if (command.centreNumber() == null || command.centreNumber().isBlank()) {
      throw new IllegalArgumentException("Centre number is required.");
    }
    if (command.candidateNumber() == null || command.candidateNumber().isBlank()) {
      throw new IllegalArgumentException("Candidate number is required.");
    }
  }

  private List<ApplicantQualificationResult> createQualificationResults(
      ApplicantQualificationSitting sitting, List<CreateQualificationResultCommand> commands) {
    List<UUID> subjectIds =
        commands.stream().map(CreateQualificationResultCommand::subjectId).toList();
    if (new LinkedHashSet<>(subjectIds).size() != subjectIds.size()) {
      throw new IllegalArgumentException("The same subject cannot be added more than once.");
    }
    Map<UUID, AdmissionSubject> subjects =
        subjectRepository.findAllById(subjectIds).stream()
            .filter(subject -> subject.isActive() && !subject.isDeleted())
            .collect(Collectors.toMap(AdmissionSubject::getId, Function.identity()));
    if (subjects.size() != subjectIds.size()) {
      throw new IllegalArgumentException("One or more admission subjects were not found.");
    }
    return commands.stream()
        .map(
            command -> {
              AdmissionSubject subject = subjects.get(command.subjectId());
              validateSubjectLevel(sitting.getLevel(), subject);
              return new ApplicantQualificationResult(
                  sitting,
                  subject,
                  subject.getName(),
                  command.grade().trim().toUpperCase(Locale.ROOT),
                  null,
                  null,
                  command.principalSubject());
            })
        .toList();
  }

  private QualificationAwardType normalizeAwardType(
      QualificationLevel level, String awardTypeCode) {
    if (level == QualificationLevel.O_LEVEL || level == QualificationLevel.A_LEVEL) return null;
    String fallback =
        switch (level) {
          case DIPLOMA -> "DIPLOMA";
          case DEGREE -> "DEGREE";
          case PROFESSIONAL -> "PROFESSIONAL";
          default -> "OTHER";
        };
    try {
      return QualificationAwardType.valueOf(
          awardTypeCode == null || awardTypeCode.isBlank()
              ? fallback
              : awardTypeCode.trim().toUpperCase(Locale.ROOT));
    } catch (IllegalArgumentException exception) {
      throw new IllegalArgumentException("Unsupported qualification award type.", exception);
    }
  }

  private void validateQualificationEvidence(
      Application application, QualificationLevel level, String awardTypeCode, UUID documentId) {
    DocumentsReportingClient.UploadedDocumentSnapshot document =
        documentsReportingClient.getUploadedDocument(documentId);
    if (!"APPLICATION".equals(document.ownerType())
        || !application.getId().equals(document.ownerId())) {
      throw new org.springframework.security.access.AccessDeniedException(
          "Qualification evidence is not owned by this application.");
    }
    if ("REJECTED".equals(document.verificationStatus())) {
      throw new IllegalStateException("Rejected qualification evidence must be replaced.");
    }
    Set<String> compatibleCodes = new LinkedHashSet<>();
    compatibleCodes.add("ACADEMIC_QUALIFICATION_EVIDENCE");
    compatibleCodes.add("ACADEMIC_QUALIFICATIONS");
    compatibleCodes.add(level.name());
    if (awardTypeCode != null && !awardTypeCode.isBlank()) {
      compatibleCodes.add(awardTypeCode.trim().toUpperCase(Locale.ROOT));
    }
    if (!compatibleCodes.contains(document.documentTypeCode())) {
      throw new IllegalArgumentException(
          "The uploaded evidence type does not match this qualification.");
    }
  }

  @Transactional
  public ApplicationWorkspace deleteQualificationSitting(
      UUID applicationId, UUID applicantUserId, UUID sittingId, long expectedVersion) {
    Application application = requireOwnedDraft(applicationId, applicantUserId);
    ApplicantQualificationSitting sitting =
        qualificationSittingRepository
            .findByIdAndApplicationIdAndDeletedAtIsNull(sittingId, applicationId)
            .orElseThrow(
                () -> new IllegalArgumentException("Qualification sitting was not found."));
    assertVersion(sitting.getVersion(), expectedVersion, "Qualification sitting");
    qualificationResultRepository
        .findAllByQualificationSittingIdAndDeletedAtIsNullOrderBySubjectNameSnapshotAsc(sittingId)
        .forEach(result -> result.markDeleted(applicantUserId));
    sitting.markDeleted(applicantUserId);
    invalidateDeclaration(application);
    return workspace(application);
  }

  @Transactional
  public ApplicationWorkspace addQualificationResults(
      UUID applicationId,
      UUID applicantUserId,
      UUID sittingId,
      List<CreateQualificationResultCommand> commands) {
    Application application = requireOwnedDraft(applicationId, applicantUserId);
    ApplicantQualificationSitting sitting =
        qualificationSittingRepository
            .findByIdAndApplicationIdAndDeletedAtIsNull(sittingId, applicationId)
            .orElseThrow(
                () -> new IllegalArgumentException("Qualification sitting was not found."));
    if (commands == null || commands.isEmpty()) {
      throw new IllegalArgumentException("Add at least one qualification result.");
    }

    List<UUID> requestedSubjectIds =
        commands.stream().map(CreateQualificationResultCommand::subjectId).toList();
    if (new LinkedHashSet<>(requestedSubjectIds).size() != requestedSubjectIds.size()) {
      throw new IllegalArgumentException("The same subject cannot be added more than once.");
    }
    LinkedHashSet<UUID> existingSubjectIds =
        new LinkedHashSet<>(
            qualificationResultRepository.findActiveSubjectIdsByQualificationSittingId(sittingId));
    if (requestedSubjectIds.stream().anyMatch(existingSubjectIds::contains)) {
      throw new IllegalArgumentException(
          "One or more selected subjects have already been captured for this sitting.");
    }

    Map<UUID, AdmissionSubject> subjectsById =
        subjectRepository.findAllById(requestedSubjectIds).stream()
            .filter(subject -> subject.isActive() && !subject.isDeleted())
            .collect(Collectors.toMap(AdmissionSubject::getId, Function.identity()));
    if (subjectsById.size() != requestedSubjectIds.size()) {
      throw new IllegalArgumentException("One or more admission subjects were not found.");
    }

    List<ApplicantQualificationResult> results =
        commands.stream()
            .map(
                command -> {
                  AdmissionSubject subject = subjectsById.get(command.subjectId());
                  validateSubjectLevel(sitting.getLevel(), subject);
                  return new ApplicantQualificationResult(
                      sitting,
                      subject,
                      subject.getName(),
                      command.grade().trim().toUpperCase(Locale.ROOT),
                      null,
                      null,
                      command.principalSubject());
                })
            .toList();
    qualificationResultRepository.saveAllAndFlush(results);
    invalidateDeclaration(application);
    return workspace(application);
  }

  @Transactional
  public ApplicationWorkspace saveQualificationResult(
      UUID applicationId,
      UUID applicantUserId,
      UUID sittingId,
      UUID resultId,
      UUID subjectId,
      String grade,
      Boolean principalSubject,
      long expectedVersion) {
    Application application = requireOwnedDraft(applicationId, applicantUserId);
    ApplicantQualificationSitting sitting =
        qualificationSittingRepository
            .findByIdAndApplicationIdAndDeletedAtIsNull(sittingId, applicationId)
            .orElseThrow(
                () -> new IllegalArgumentException("Qualification sitting was not found."));
    AdmissionSubject subject =
        subjectRepository
            .findById(subjectId)
            .filter(value -> value.isActive() && !value.isDeleted())
            .orElseThrow(() -> new IllegalArgumentException("Admission subject was not found."));
    validateSubjectLevel(sitting.getLevel(), subject);
    ApplicantQualificationResult result;
    if (resultId == null) {
      result =
          new ApplicantQualificationResult(
              sitting,
              subject,
              subject.getName(),
              grade.trim().toUpperCase(Locale.ROOT),
              null,
              null,
              principalSubject);
    } else {
      result =
          qualificationResultRepository
              .findByIdAndQualificationSittingIdAndDeletedAtIsNull(resultId, sittingId)
              .orElseThrow(
                  () -> new IllegalArgumentException("Qualification result was not found."));
      assertVersion(result.getVersion(), expectedVersion, "Qualification result");
      if (result.getSubject() == null || !result.getSubject().getId().equals(subjectId)) {
        throw new IllegalArgumentException("Subject cannot change after a result is created.");
      }
      result.update(grade, null, null, principalSubject);
    }
    qualificationResultRepository.saveAndFlush(result);
    invalidateDeclaration(application);
    return workspace(application);
  }

  @Transactional
  public ApplicationWorkspace deleteQualificationResult(
      UUID applicationId,
      UUID applicantUserId,
      UUID sittingId,
      UUID resultId,
      long expectedVersion) {
    Application application = requireOwnedDraft(applicationId, applicantUserId);
    qualificationSittingRepository
        .findByIdAndApplicationIdAndDeletedAtIsNull(sittingId, applicationId)
        .orElseThrow(() -> new IllegalArgumentException("Qualification sitting was not found."));
    ApplicantQualificationResult result =
        qualificationResultRepository
            .findByIdAndQualificationSittingIdAndDeletedAtIsNull(resultId, sittingId)
            .orElseThrow(() -> new IllegalArgumentException("Qualification result was not found."));
    assertVersion(result.getVersion(), expectedVersion, "Qualification result");
    result.markDeleted(applicantUserId);
    invalidateDeclaration(application);
    return workspace(application);
  }

  @Transactional
  public void reopenQualificationsForApplicantCorrection(UUID applicationId) {
    qualificationSittingRepository
        .findAllByApplicationIdAndDeletedAtIsNullOrderByYearWrittenDesc(applicationId)
        .forEach(
            sitting -> {
              sitting.reopenForApplicantCorrection();
              qualificationResultRepository
                  .findAllByQualificationSittingIdAndDeletedAtIsNullOrderBySubjectNameSnapshotAsc(
                      sitting.getId())
                  .forEach(ApplicantQualificationResult::reopenForApplicantCorrection);
            });
  }

  @Transactional
  public ApplicationWorkspace replaceProgrammeChoices(
      UUID applicationId,
      UUID actorUserId,
      List<UUID> programmeIds,
      boolean staffAmendment,
      String changeReason) {
    return replaceStructuredProgrammeChoices(
        applicationId,
        actorUserId,
        programmeIds.stream()
            .map(programmeId -> new ProgrammeChoiceSelection(programmeId, List.of()))
            .toList(),
        staffAmendment,
        changeReason);
  }

  @Transactional
  public ApplicationWorkspace replaceStructuredProgrammeChoices(
      UUID applicationId,
      UUID actorUserId,
      List<ProgrammeChoiceSelection> requestedChoices,
      boolean staffAmendment,
      String changeReason) {
    Application application =
        staffAmendment
            ? assistedDraft(applicationId, actorUserId, "programme choices", changeReason)
            : requireOwnedDraft(applicationId, actorUserId);
    storeProgrammeChoices(application, actorUserId, requestedChoices, null);
    invalidateDeclaration(application);
    return workspace(application);
  }

  void checkProgrammeSelections(Application application, List<ProgrammeChoiceSelection> requested) {
    validateProgrammeSelections(application, requested);
  }

  List<ProgrammeChoiceSelection> savedPreferenceOrder(UUID applicationId) {
    return activeProgrammeChoices(applicationId).stream()
        .filter(
            choice ->
                choice.getChoiceSource()
                    == zw.ac.uz.emhare.admissions.domain.model.ProgrammeChoiceSource
                        .APPLICANT_CHOICE)
        .map(
            choice ->
                new ProgrammeChoiceSelection(
                    choice.getProgrammeId(),
                    entryOptionSelectionRepository
                        .findAllByProgrammeChoice_IdAndDeletedAtIsNullOrderByPreferenceRankAsc(
                            choice.getId())
                        .stream()
                        .map(ApplicationProgrammeEntryOptionSelection::getEntryOptionId)
                        .toList()))
        .toList();
  }

  /**
   * Retire all decided choices and restore the applicant’s original, immutable programme snapshots.
   */
  void restoreSubmittedPreferences(Application application, UUID actor) {
    var originals = activeProgrammeChoices(application.getId());
    originals.forEach(choice -> choice.markDeleted(actor));
    programmeChoiceRepository.saveAllAndFlush(originals);
    for (var original : originals) {
      if (original.getChoiceSource()
          != zw.ac.uz.emhare.admissions.domain.model.ProgrammeChoiceSource.APPLICANT_CHOICE)
        continue;
      var replacement = programmeChoiceRepository.saveAndFlush(original.pendingCopy());
      var entries =
          entryOptionSelectionRepository
              .findAllByProgrammeChoice_IdAndDeletedAtIsNullOrderByPreferenceRankAsc(
                  original.getId())
              .stream()
              .map(
                  item ->
                      new ApplicationProgrammeEntryOptionSelection(
                          replacement,
                          item.getEntryOptionId(),
                          item.getEntryOptionCode(),
                          item.getEntryOptionName(),
                          item.getPreferenceRank()))
              .toList();
      entryOptionSelectionRepository.saveAll(entries);
    }
  }

  void storeProgrammeChoices(
      Application application,
      UUID actorUserId,
      List<ProgrammeChoiceSelection> requestedChoices,
      UUID approvedChangeId) {
    UUID applicationId = application.getId();
    List<ValidatedProgrammeChoice> selections =
        validateProgrammeSelections(application, requestedChoices);
    List<ApplicationProgrammeChoice> currentChoices =
        programmeChoiceRepository.findAllByApplicationIdOrderByChoiceRankAsc(applicationId).stream()
            .filter(choice -> !choice.isDeleted())
            .toList();
    currentChoices.forEach(choice -> choice.markDeleted(actorUserId));
    programmeChoiceRepository.saveAllAndFlush(currentChoices);
    List<ApplicationProgrammeChoice> replacements = new ArrayList<>();
    for (int index = 0; index < selections.size(); index++) {
      var replacement =
          new ApplicationProgrammeChoice(application, selections.get(index).programme(), index + 1);
      if (approvedChangeId != null) replacement.recordChangeSource(approvedChangeId);
      replacements.add(replacement);
    }
    programmeChoiceRepository.saveAllAndFlush(replacements);
    List<ApplicationProgrammeEntryOptionSelection> entrySelections = new ArrayList<>();
    for (int choiceIndex = 0; choiceIndex < replacements.size(); choiceIndex++) {
      ApplicationProgrammeChoice programmeChoice = replacements.get(choiceIndex);
      List<EntryOptionSnapshot> entryOptions = selections.get(choiceIndex).entryOptions();
      for (int entryIndex = 0; entryIndex < entryOptions.size(); entryIndex++) {
        EntryOptionSnapshot entry = entryOptions.get(entryIndex);
        entrySelections.add(
            new ApplicationProgrammeEntryOptionSelection(
                programmeChoice, entry.id(), entry.code(), entry.name(), entryIndex + 1));
      }
    }
    if (!entrySelections.isEmpty()) entryOptionSelectionRepository.saveAllAndFlush(entrySelections);
  }

  @Transactional
  public ApplicationWorkspace acceptDeclaration(
      UUID applicationId, UUID applicantUserId, boolean accepted, String version) {
    Application application = requireOwnedDraft(applicationId, applicantUserId);
    if (!accepted) {
      application.invalidateDeclaration();
      return workspace(application);
    }
    refreshSectionProgress(application);
    List<ApplicationSection> blockers =
        sectionRepository
            .findAllByApplicationIdAndDeletedAtIsNullOrderBySortOrderAsc(applicationId)
            .stream()
            .filter(ApplicationSection::isRequired)
            .filter(section -> !"REVIEW_DECLARATION".equals(section.getSectionCode()))
            .filter(section -> !section.isComplete())
            .toList();
    if (!blockers.isEmpty()) {
      throw new IllegalStateException(
          "Complete all required application sections before accepting the declaration.");
    }
    if (!CURRENT_DECLARATION_VERSION.equals(version)) {
      throw new IllegalArgumentException(
          "The declaration has changed. Refresh and review the current declaration.");
    }
    application.acceptDeclaration(applicantUserId, version, clock.instant());
    return workspace(application);
  }

  @Transactional
  public void assertReadyForSubmission(Application application) {
    refreshSectionProgress(application);
    if (!application.isSectionsComplete()) {
      List<String> missing = missingRequirements(application);
      throw new IllegalStateException("Application is incomplete: " + String.join("; ", missing));
    }
  }

  @Transactional
  public void requireQualificationVerificationAccess(
      UUID applicationId,
      zw.ac.uz.emhare.admissions.integration.CoreIdentityClient.CoreCurrentUserProfile profile) {
    if (profile.hasCapability("ADMISSIONS_APPLICATION_REVIEW")
        || profile.hasCapability("ADMISSIONS_QUALIFICATION_VERIFY")) return;
    if (profile.hasCapability("ADMISSIONS_RESEARCH_QUALIFICATION_VERIFY")
        && requireApplication(applicationId).isResearchCase()) return;
    throw new org.springframework.security.access.AccessDeniedException(
        "This application is outside your verification assignment.");
  }

  @Transactional
  public QualificationSittingSummary recordQualificationDecision(
      UUID applicationId,
      UUID sittingId,
      UUID actorUserId,
      String decision,
      String reason,
      long expectedVersion) {
    ApplicantQualificationSitting sitting =
        qualificationSittingRepository
            .findByIdAndApplicationIdAndDeletedAtIsNull(sittingId, applicationId)
            .orElseThrow(
                () -> new IllegalArgumentException("Qualification sitting was not found."));
    assertVersion(sitting.getVersion(), expectedVersion, "Qualification sitting");
    List<ApplicantQualificationResult> results =
        qualificationResultRepository
            .findAllByQualificationSittingIdAndDeletedAtIsNullOrderBySubjectNameSnapshotAsc(
                sittingId);
    if (sitting.requiresSubjectResultsForVerification() && results.isEmpty())
      throw new IllegalStateException(
          "A qualification sitting without results cannot be verified.");
    if ("VERIFIED".equalsIgnoreCase(decision)) {
      sitting.verify(actorUserId, clock.instant());
      results.forEach(ApplicantQualificationResult::verify);
    } else if ("REJECTED".equalsIgnoreCase(decision)) {
      sitting.reject(actorUserId, reason, clock.instant());
      results.forEach(ApplicantQualificationResult::reject);
    } else {
      throw new IllegalArgumentException("Qualification decision must be VERIFIED or REJECTED.");
    }
    qualificationResultRepository.saveAll(results);
    qualificationSittingRepository.saveAndFlush(sitting);
    refreshSectionProgress(sitting.getApplication());
    return qualificationSummary(sitting);
  }

  @Transactional
  public VerificationQueue verificationQueue() {
    List<Application> applications =
        applicationRepository.findAll().stream()
            .filter(application -> !application.isDeleted())
            .filter(
                application ->
                    application.getStatus() == ApplicationStatus.SUBMITTED
                        || application.getStatus() == ApplicationStatus.UNDER_REVIEW)
            .toList();
    List<ApplicationSectionVerificationRow> sectionRows = new ArrayList<>();
    List<QualificationSittingVerificationRow> qualificationRows = new ArrayList<>();
    List<ApplicationDocumentVerificationRow> documentRows = new ArrayList<>();
    for (Application application : applications) {
      refreshSectionProgress(application);
      sectionRepository
          .findAllByApplicationIdAndDeletedAtIsNullOrderBySortOrderAsc(application.getId())
          .stream()
          .filter(ApplicationSection::isRequired)
          .forEach(
              section ->
                  sectionRows.add(
                      new ApplicationSectionVerificationRow(
                          application.getId(),
                          application.getApplicationNumber(),
                          application.getApplicant().getDisplayName(),
                          section.getSectionCode(),
                          section.getSectionName(),
                          section.getStatus().name(),
                          section.getCompletionSummary(),
                          section.getVersion())));
      qualificationSittingRepository
          .findAllByApplicationIdAndDeletedAtIsNullOrderByYearWrittenDesc(application.getId())
          .stream()
          .filter(sitting -> sitting.getVerificationStatus() != QualificationResultStatus.VERIFIED)
          .forEach(
              sitting ->
                  qualificationRows.add(
                      new QualificationSittingVerificationRow(
                          application.getId(),
                          application.getApplicationNumber(),
                          application.getApplicant().getDisplayName(),
                          qualificationSummary(sitting))));
      ApplicationDocumentRegister register = documentService.staffRegister(application.getId());
      if (!register.pendingRequirementCodes().isEmpty()
          || !register.rejectedRequirementCodes().isEmpty()) {
        documentRows.add(
            new ApplicationDocumentVerificationRow(
                application.getId(),
                application.getApplicationNumber(),
                application.getApplicant().getDisplayName(),
                register));
      }
    }
    return new VerificationQueue(sectionRows, qualificationRows, documentRows);
  }

  private ApplicationWorkspace workspace(Application application) {
    return workspace(application, false);
  }

  private ApplicationWorkspace workspace(
      Application application, boolean includeConfidentialReferenceResponses) {
    initializeSections(application);
    var scoringExclusions = synchronizeQualificationPoints(application);
    List<ApplicationSection> sections = refreshSectionProgress(application);
    return assembleWorkspace(
        application,
        includeConfidentialReferenceResponses,
        scoringExclusions,
        sections,
        documentService.staffRegister(application.getId()));
  }

  ApplicationWorkspace inspectCase(Application application) {
    return inspectCase(application, false);
  }

  ApplicationWorkspace inspectCase(Application application, boolean includeConfidentialReferences) {
    var snapshot = qualificationEligibilityService.evaluateApplication(application.getId());
    var sections =
        sectionRepository.findAllByApplicationIdAndDeletedAtIsNullOrderBySortOrderAsc(
            application.getId());
    return assembleWorkspace(
        application,
        includeConfidentialReferences,
        scoringExclusions(snapshot),
        sections,
        documentService.storedRegister(application));
  }

  private ApplicationWorkspace assembleWorkspace(
      Application application,
      boolean includeConfidentialReferenceResponses,
      Map<UUID, String> scoringExclusions,
      List<ApplicationSection> sections,
      ApplicationDocumentRegister documents) {
    Applicant applicant = application.getApplicant();
    Instant viewedAt = clock.instant();
    Map<UUID, ApplicantRefereeInvitation> latestRefereeInvitations =
        refereeInvitationService.latestInvitations(application.getId());
    List<ApplicationProgrammeChoice> choices = activeProgrammeChoices(application.getId());
    ApplicationSummary summary =
        ApplicationSummary.from(
            application,
            paymentReferenceRepository
                .findByApplicationIdAndDeletedAtIsNull(application.getId())
                .orElse(null),
            choices);
    List<String> missing = missingRequirements(sections);
    return new ApplicationWorkspace(
        summary,
        ApplicantProfileAssembler.profile(application, documents),
        sections.stream().map(ApplicationSectionSummary::from).toList(),
        nextOfKinRepository
            .findAllByApplicantIdAndDeletedAtIsNullOrderByPrimaryDescFullNameAsc(applicant.getId())
            .stream()
            .map(NextOfKinSummary::from)
            .toList(),
        schools.findAllByApplicationIdOrderByStartedOnAscSchoolNameAsc(application.getId()).stream()
            .map(SchoolAttendanceSummary::from)
            .toList(),
        employmentRepository
            .findAllByApplicantIdAndDeletedAtIsNullOrderByStartedOnDesc(applicant.getId())
            .stream()
            .map(EmploymentHistorySummary::from)
            .toList(),
        refereeNominationRepository
            .findAllByApplicationIdAndCurrentTrueAndDeletedAtIsNullOrderByCreatedAtAsc(
                application.getId())
            .stream()
            .map(
                nomination ->
                    RefereeSummary.from(
                        nomination,
                        latestRefereeInvitations.get(nomination.getReferee().getId()),
                        includeConfidentialReferenceResponses,
                        viewedAt))
            .toList(),
        priorUzDeclarationRepository
            .findByApplicationIdAndDeletedAtIsNull(application.getId())
            .map(
                declaration ->
                    new PriorUzDeclarationSummary(
                        declaration.isPreviouslyStudiedAtUz(),
                        declaration.getRegistrationNumber(),
                        declaration.getEnrolmentStartedOn(),
                        declaration.getEnrolmentEndedOn(),
                        declaration.getPreviouslyAcceptedOffer(),
                        declaration.getPreviouslyTookUpPlace(),
                        declaration.getVersion()))
            .orElse(null),
        application.isProfessionalAchievementsDeclaredNone(),
        professionalAchievementRepository
            .findAllByApplicationIdAndDeletedAtIsNullOrderByCreatedAtAsc(application.getId())
            .stream()
            .map(
                achievement ->
                    new ProfessionalAchievementSummary(
                        achievement.getId(),
                        achievement.getType().name(),
                        achievement.getTitle(),
                        achievement.getOrganisation(),
                        achievement.getAchievedOn(),
                        achievement.getDescription(),
                        achievement.getVersion()))
            .toList(),
        choices.stream()
            .flatMap(
                choice ->
                    entryOptionSelectionRepository
                        .findAllByProgrammeChoice_IdAndDeletedAtIsNullOrderByPreferenceRankAsc(
                            choice.getId())
                        .stream())
            .map(
                selection ->
                    new ProgrammeEntryPreferenceSummary(
                        selection.getProgrammeChoiceId(),
                        selection.getEntryOptionId(),
                        selection.getEntryOptionCode(),
                        selection.getEntryOptionName(),
                        selection.getPreferenceRank()))
            .toList(),
        qualificationSittingRepository
            .findAllByApplicationIdAndDeletedAtIsNullOrderByYearWrittenDesc(application.getId())
            .stream()
            .map(sitting -> qualificationSummary(sitting, scoringExclusions))
            .toList(),
        documents,
        identityNameCorrectionRepository
            .findFirstByApplicationIdAndStatusNotAndDeletedAtIsNullOrderByUpdatedAtDesc(
                application.getId(),
                zw.ac.uz.emhare.admissions.domain.model.IdentityNameCorrectionStatus.SUPERSEDED)
            .map(IdentityNameCorrectionSummary::from)
            .filter(IdentityNameCorrectionSummary::hasMismatch)
            .orElse(null),
        application.canSubmit(),
        missing,
        application.getDeclarationAcceptedAt(),
        application.getDeclarationVersion(),
        workflowProgressService.progress(application.getId()));
  }

  private List<ApplicationSection> refreshSectionProgress(Application application) {
    List<ApplicationSection> sections =
        sectionRepository.findAllByApplicationIdAndDeletedAtIsNullOrderBySortOrderAsc(
            application.getId());
    if (sections.isEmpty()) {
      initializeSections(application);
      sections =
          sectionRepository.findAllByApplicationIdAndDeletedAtIsNullOrderBySortOrderAsc(
              application.getId());
    }
    Map<String, ApplicationSection> byCode =
        sections.stream()
            .collect(
                Collectors.toMap(
                    ApplicationSection::getSectionCode,
                    Function.identity(),
                    (left, right) -> left,
                    LinkedHashMap::new));
    Applicant applicant = application.getApplicant();
    Instant now = clock.instant();
    ApplicationDocumentRegister documents = documentService.staffRegister(application.getId());
    var profile = ApplicantProfileAssembler.profile(application, documents);
    updateSection(
        byCode.get("PERSONAL_DETAILS"),
        profile.missingRequiredFields().isEmpty(),
        profile.missingRequiredFields().isEmpty()
            ? "Applicant details complete."
            : String.join(", ", profile.missingRequiredFields()),
        now);
    updateCountSection(
        byCode.get("NEXT_OF_KIN"),
        nextOfKinRepository.countByApplicantIdAndDeletedAtIsNull(applicant.getId()),
        now);
    var completeSittings =
        qualificationSittingRepository
            .findAllByApplicationIdAndDeletedAtIsNullOrderByYearWrittenDesc(application.getId())
            .stream()
            .filter(
                sitting ->
                    sitting.hasCompleteEvidence(
                        qualificationResultRepository
                            .countByQualificationSittingIdAndDeletedAtIsNull(sitting.getId())))
            .filter(
                sitting ->
                    application.getEntryType() == null || sitting.getSchoolAttendanceId() != null)
            .map(ApplicantQualificationSitting::getLevel)
            .toList();
    var qualificationSection = byCode.get("QUALIFICATIONS");
    String missingQualification =
        application.getEntryType() == null
            ? null
            : application.getEntryType().missing(completeSittings);
    if (application.getEntryType() == null) {
      updateCountSection(qualificationSection, completeSittings.size(), now);
    } else if (qualificationSection != null) {
      qualificationSection.recordStatus(
          missingQualification == null
              ? ApplicationSectionStatus.COMPLETE
              : ApplicationSectionStatus.IN_PROGRESS,
          missingQualification == null ? "Qualifications captured." : missingQualification,
          now);
    }
    updateCountSection(
        byCode.get("EMPLOYMENT_HISTORY"),
        employmentRepository.countByApplicantIdAndDeletedAtIsNull(applicant.getId()),
        now);
    updateSection(
        byCode.get("PRIOR_UZ_STUDY"),
        priorUzDeclarationRepository
            .findByApplicationIdAndDeletedAtIsNull(application.getId())
            .isPresent(),
        priorUzDeclarationRepository
                .findByApplicationIdAndDeletedAtIsNull(application.getId())
                .isPresent()
            ? "Prior UZ study declaration completed."
            : "Declare whether you previously studied at UZ.",
        now);
    long achievementCount =
        professionalAchievementRepository
            .findAllByApplicationIdAndDeletedAtIsNullOrderByCreatedAtAsc(application.getId())
            .size();
    boolean achievementsComplete =
        application.isProfessionalAchievementsDeclaredNone() || achievementCount > 0;
    updateSection(
        byCode.get("PROFESSIONAL_ACHIEVEMENTS"),
        achievementsComplete,
        achievementsComplete
            ? application.isProfessionalAchievementsDeclaredNone()
                ? "Applicant declared no professional achievements."
                : achievementCount + " professional achievement(s) captured."
            : "Add professional achievements or explicitly declare none.",
        now);
    updateCountSection(
        byCode.get("REFEREES"),
        refereeInvitationService.countCurrentSubmittedReferences(application.getId()),
        now);
    updateCountSection(
        byCode.get("PROGRAMME_CHOICES"), activeProgrammeChoices(application.getId()).size(), now);
    updateSection(
        byCode.get("DOCUMENTS"),
        documents.requiredDocumentsUploaded(),
        documents.requiredDocumentsUploaded()
            ? "Required documents uploaded."
            : "Required documents are missing or rejected.",
        now);
    var paymentReadiness = paymentSubmissionReadinessService.evaluate(application);
    updateSection(
        byCode.get("PAYMENT"),
        paymentReadiness.readyForSubmission(),
        paymentReadiness.summary(),
        now);
    updateSection(
        byCode.get("REVIEW_DECLARATION"),
        application.isDeclarationAccepted(),
        application.isDeclarationAccepted()
            ? "Applicant declaration accepted."
            : "Review and accept the applicant declaration.",
        now);
    sectionRepository.saveAll(sections);
    boolean complete =
        sections.stream()
            .filter(ApplicationSection::isRequired)
            .allMatch(ApplicationSection::isComplete);
    application.recordSectionCompleteness(complete && missingQualification == null);
    applicationRepository.save(application);
    return sections;
  }

  private Map<UUID, String> synchronizeQualificationPoints(Application application) {
    var pointsSnapshot =
        qualificationEligibilityService.recalculateApplicationPoints(application.getId());
    if (application.getCalculatedTotalPoints() == null
        || application.getCalculatedTotalPoints().compareTo(pointsSnapshot.totalPoints()) != 0) {
      application.recordCalculatedPoints(pointsSnapshot.totalPoints(), clock.instant());
      applicationRepository.save(application);
    }
    return scoringExclusions(pointsSnapshot);
  }

  private Map<UUID, String> scoringExclusions(
      QualificationPointsCalculator.EligibilitySnapshot pointsSnapshot) {
    Map<UUID, String> scoringExclusions = new java.util.HashMap<>();
    pointsSnapshot
        .excludedResults()
        .forEach(
            excluded ->
                scoringExclusions.put(excluded.result().getId(), excluded.reason().description()));
    var counted = QualificationPointsCalculator.bestThree(pointsSnapshot.consideredResults());
    pointsSnapshot.consideredResults().stream()
        .filter(
            item ->
                item.result().getQualificationSitting().getLevel() == QualificationLevel.A_LEVEL
                    && !counted.contains(item))
        .forEach(
            item ->
                scoringExclusions.put(
                    item.result().getId(), "Outside the best three A Level subjects"));
    return scoringExclusions;
  }

  private void updateCountSection(ApplicationSection section, long count, Instant now) {
    if (section == null) return;
    int minimum = Math.max(1, section.getMinimumRecords());
    updateSection(
        section, count >= minimum, count + " of " + minimum + " required record(s) captured.", now);
  }

  private void updateSection(
      ApplicationSection section, boolean complete, String summary, Instant now) {
    if (section == null) return;
    if (!section.isRequired() && !complete) {
      section.recordStatus(
          ApplicationSectionStatus.COMPLETE, "Not required for this application route.", now);
    } else {
      section.recordStatus(
          complete ? ApplicationSectionStatus.COMPLETE : ApplicationSectionStatus.IN_PROGRESS,
          summary,
          now);
    }
  }

  private List<String> missingRequirements(Application application) {
    return missingRequirements(
        sectionRepository.findAllByApplicationIdAndDeletedAtIsNullOrderBySortOrderAsc(
            application.getId()));
  }

  private List<String> missingRequirements(List<ApplicationSection> sections) {
    return sections.stream()
        .filter(ApplicationSection::isRequired)
        .filter(section -> !section.isComplete())
        .map(
            section ->
                section.getSectionName()
                    + ": "
                    + (section.getCompletionSummary() == null
                        ? "Incomplete"
                        : section.getCompletionSummary()))
        .toList();
  }

  private List<ApplicationTypeSection> ensureDefinitions(ApplicationType applicationType) {
    List<ApplicationTypeSection> definitions =
        sectionDefinitionRepository
            .findAllByApplicationTypeIdAndActiveTrueAndDeletedAtIsNullOrderBySortOrderAsc(
                applicationType.getId());
    if (!definitions.isEmpty()) return definitions;
    List<ApplicationTypeSection> defaults =
        ApplicationSectionTemplate.defaults(applicationType).stream()
            .map(
                template ->
                    new ApplicationTypeSection(
                        applicationType,
                        template.code(),
                        template.name(),
                        template.required(),
                        template.repeatable(),
                        template.minimumRecords(),
                        template.sortOrder()))
            .toList();
    return sectionDefinitionRepository.saveAllAndFlush(defaults);
  }

  private QualificationSittingSummary qualificationSummary(ApplicantQualificationSitting sitting) {
    return qualificationSummary(sitting, java.util.Collections.emptyMap());
  }

  private QualificationSittingSummary qualificationSummary(
      ApplicantQualificationSitting sitting, Map<UUID, String> scoringExclusions) {
    ReferenceOption examBody =
        sitting.getExamBody() == null
            ? null
            : new ReferenceOption(
                sitting.getExamBody().getId(),
                sitting.getExamBody().getCode(),
                sitting.getExamBody().getName(),
                null);
    List<QualificationResultSummary> results =
        qualificationResultRepository
            .findAllByQualificationSittingIdAndDeletedAtIsNullOrderBySubjectNameSnapshotAsc(
                sitting.getId())
            .stream()
            .map(
                result ->
                    new QualificationResultSummary(
                        result.getId(),
                        result.getExamBody() == null
                            ? null
                            : new ReferenceOption(
                                result.getExamBody().getId(),
                                result.getExamBody().getCode(),
                                result.getExamBody().getName(),
                                null),
                        result.getExamYear(),
                        result.getSubject() == null
                            ? null
                            : new ReferenceOption(
                                result.getSubject().getId(),
                                result.getSubject().getCode(),
                                result.getSubject().getName(),
                                result.getSubject().isScienceSubject()),
                        result.getSubjectNameSnapshot(),
                        result.getGrade(),
                        result.getMark(),
                        result.getPoints(),
                        scoringExclusions.get(result.getId()),
                        result.getPrincipalSubject(),
                        result.getResultStatus().name(),
                        result.getVersion()))
            .toList();
    return new QualificationSittingSummary(
        sitting.getId(),
        sitting.getSchoolAttendanceId(),
        sitting.getLevel().name(),
        examBody,
        sitting.getInstitutionName(),
        sitting.getCentreNumber(),
        sitting.getCandidateNumber(),
        sitting.getYearWritten(),
        sitting.getDurationMonths(),
        sitting.getCountryId(),
        sitting.getDocumentId(),
        sitting.getAwardType() == null ? null : sitting.getAwardType().name(),
        sitting.getQualificationName(),
        sitting.getVerificationStatus().name(),
        sitting.getVerifiedByUserId(),
        sitting.getVerifiedAt(),
        sitting.getRejectionReason(),
        results,
        sitting.getVersion());
  }

  private List<ApplicationProgrammeChoice> activeProgrammeChoices(UUID applicationId) {
    return programmeChoiceRepository
        .findAllByApplicationIdOrderByChoiceRankAsc(applicationId)
        .stream()
        .filter(choice -> !choice.isDeleted())
        .toList();
  }

  private List<ValidatedProgrammeChoice> validateProgrammeSelections(
      Application application, List<ProgrammeChoiceSelection> requestedChoices) {
    if (requestedChoices == null || requestedChoices.isEmpty()) {
      throw new IllegalArgumentException("At least one programme choice is required.");
    }
    if (requestedChoices.size() > application.getMaximumProgrammeChoices()) {
      throw new IllegalArgumentException(
          "This intake allows a maximum of "
              + application.getMaximumProgrammeChoices()
              + " programme choices.");
    }
    int minimumProgrammeChoices =
        sectionRepository
            .findAllByApplicationIdAndDeletedAtIsNullOrderBySortOrderAsc(application.getId())
            .stream()
            .filter(section -> "PROGRAMME_CHOICES".equals(section.getSectionCode()))
            .mapToInt(ApplicationSection::getMinimumRecords)
            .findFirst()
            .orElse(1);
    if (requestedChoices.size() < Math.max(1, minimumProgrammeChoices)) {
      throw new IllegalArgumentException(
          "This application route requires at least "
              + Math.max(1, minimumProgrammeChoices)
              + " programme choices.");
    }
    List<UUID> programmeIds =
        requestedChoices.stream().map(ProgrammeChoiceSelection::programmeId).toList();
    if (new LinkedHashSet<>(programmeIds).size() != programmeIds.size()) {
      throw new IllegalArgumentException("The same programme cannot be selected more than once.");
    }
    Map<UUID, zw.ac.uz.emhare.admissions.domain.model.ApplicationProgrammeOptionSnapshot>
        available =
            programmeOptionSnapshotRepository
                .findAllByApplicationIdAndProgrammeIdInAndDeletedAtIsNull(
                    application.getId(), programmeIds)
                .stream()
                .collect(
                    Collectors.toMap(
                        zw.ac.uz.emhare.admissions.domain.model.ApplicationProgrammeOptionSnapshot
                            ::getProgrammeId,
                        Function.identity()));
    return requestedChoices.stream()
        .map(requested -> validatedChoice(available.get(requested.programmeId()), requested))
        .toList();
  }

  private ValidatedProgrammeChoice validatedChoice(
      zw.ac.uz.emhare.admissions.domain.model.ApplicationProgrammeOptionSnapshot option,
      ProgrammeChoiceSelection requested) {
    if (option == null)
      throw new IllegalArgumentException(
          "Selected programme is outside this application's eligible programme snapshot: "
              + requested.programmeId());
    List<EntryOptionSnapshot> availableEntryOptions = entryOptions(option.getEntryOptionsJson());
    List<UUID> entryOptionIds =
        requested.entryOptionIds() == null ? List.of() : requested.entryOptionIds();
    if (new LinkedHashSet<>(entryOptionIds).size() != entryOptionIds.size()) {
      throw new IllegalArgumentException(
          "The same entry option cannot be selected more than once.");
    }
    if (entryOptionIds.size() < option.getMinimumEntryOptionSelections()
        || entryOptionIds.size() > option.getMaximumEntryOptionSelections()) {
      throw new IllegalArgumentException(
          "Programme "
              + option.getProgrammeCode()
              + " requires between "
              + option.getMinimumEntryOptionSelections()
              + " and "
              + option.getMaximumEntryOptionSelections()
              + " entry-option selections.");
    }
    Map<UUID, EntryOptionSnapshot> byId =
        availableEntryOptions.stream()
            .collect(Collectors.toMap(EntryOptionSnapshot::id, Function.identity()));
    List<EntryOptionSnapshot> selectedEntries =
        entryOptionIds.stream()
            .map(
                entryOptionId -> {
                  EntryOptionSnapshot entry = byId.get(entryOptionId);
                  if (entry == null)
                    throw new IllegalArgumentException(
                        "Selected entry option is outside the programme snapshot: "
                            + entryOptionId);
                  return entry;
                })
            .toList();
    return new ValidatedProgrammeChoice(option.toProgrammeSelectionSnapshot(), selectedEntries);
  }

  /**
   * Append an Admissions-assigned programme (ADR-0034) validated against the application's
   * programme snapshot, with its entry-option preferences.
   */
  ApplicationProgrammeChoice appendAssignedProgramme(
      Application application, ProgrammeChoiceSelection requested, int choiceRank) {
    var option =
        programmeOptionSnapshotRepository
            .findAllByApplicationIdAndProgrammeIdInAndDeletedAtIsNull(
                application.getId(), List.of(requested.programmeId()))
            .stream()
            .findFirst()
            .orElse(null);
    ValidatedProgrammeChoice validated = validatedChoice(option, requested);
    ApplicationProgrammeChoice assigned =
        programmeChoiceRepository.saveAndFlush(
            ApplicationProgrammeChoice.admissionsReassignment(
                application, validated.programme(), choiceRank));
    List<ApplicationProgrammeEntryOptionSelection> entries = new ArrayList<>();
    for (int index = 0; index < validated.entryOptions().size(); index++) {
      EntryOptionSnapshot entry = validated.entryOptions().get(index);
      entries.add(
          new ApplicationProgrammeEntryOptionSelection(
              assigned, entry.id(), entry.code(), entry.name(), index + 1));
    }
    if (!entries.isEmpty()) entryOptionSelectionRepository.saveAllAndFlush(entries);
    return assigned;
  }

  @SuppressWarnings("unchecked")
  List<EntryOptionSnapshot> entryOptions(String json) {
    try {
      Object parsed = objectMapper.readValue(json, Object.class);
      if (!(parsed instanceof List<?> values)) return List.of();
      return values.stream()
          .map(
              value -> {
                Map<String, Object> map = (Map<String, Object>) value;
                return new EntryOptionSnapshot(
                    UUID.fromString(String.valueOf(map.get("id"))),
                    String.valueOf(map.get("code")),
                    String.valueOf(map.get("name")));
              })
          .toList();
    } catch (RuntimeException exception) {
      throw new IllegalStateException("Programme entry-option snapshot is invalid.", exception);
    }
  }

  private void validateSubjectLevel(QualificationLevel level, AdmissionSubject subject) {
    if (subject == null) return;
    SubjectLevel expected =
        switch (level) {
          case O_LEVEL -> SubjectLevel.O_LEVEL;
          case A_LEVEL -> SubjectLevel.A_LEVEL;
          default -> SubjectLevel.OTHER;
        };
    if (subject.getLevel() != expected) {
      throw new IllegalArgumentException(
          "Selected subject does not belong to the qualification level.");
    }
  }

  private QualificationLevel qualificationLevel(String value) {
    try {
      return QualificationLevel.valueOf(value.trim().toUpperCase(Locale.ROOT));
    } catch (Exception exception) {
      throw new IllegalArgumentException("Unsupported qualification level: " + value, exception);
    }
  }

  private ApplicationProfessionalAchievement.Type professionalAchievementType(String value) {
    try {
      return ApplicationProfessionalAchievement.Type.valueOf(value.trim().toUpperCase(Locale.ROOT));
    } catch (Exception exception) {
      throw new IllegalArgumentException(
          "Unsupported professional achievement type: " + value, exception);
    }
  }

  public record ProfessionalAchievementInput(
      String type,
      String title,
      String organisation,
      java.time.LocalDate achievedOn,
      String description) {}

  public record EntryOptionSnapshot(UUID id, String code, String name) {}

  private record ValidatedProgrammeChoice(
      ProgrammeSelectionSnapshot programme, List<EntryOptionSnapshot> entryOptions) {}

  private void assertUniqueNominationContacts(
      UUID applicationId, UUID refereeId, SaveRefereeRequest request) {
    String email = ApplicationRefereeNomination.normalizeEmail(request.email());
    String mobile = ApplicationRefereeNomination.normalizePhone(request.phoneNumber());
    String workTelephone = ApplicationRefereeNomination.normalizePhone(request.workPhoneNumber());
    boolean duplicate =
        refereeNominationRepository
            .findAllByApplicationIdAndCurrentTrueAndDeletedAtIsNullOrderByCreatedAtAsc(
                applicationId)
            .stream()
            .filter(nomination -> !nomination.getReferee().getId().equals(refereeId))
            .anyMatch(
                nomination ->
                    nomination.getNormalizedEmail().equals(email)
                        || nomination.usesPhoneNumber(mobile)
                        || nomination.usesPhoneNumber(workTelephone));
    if (duplicate) {
      throw new IllegalArgumentException(
          "Each nominated referee must have a distinct email address and supplied phone number.");
    }
  }

  private Application assistedDraft(UUID applicationId, UUID actor, String section, String source) {
    if (source == null || source.trim().length() < 10 || source.trim().length() > 500)
      throw new IllegalArgumentException(
          "Describe the source of the assisted entry in 10 to 500 characters.");
    var draft =
        requireDraft(
            applicationRepository
                .lockActiveApplication(applicationId)
                .orElseThrow(() -> new IllegalArgumentException("Application not found.")));
    caseEvents.save(
        new ApplicationStatusEvent(
            draft,
            draft.getStatus(),
            draft.getStatus(),
            "Staff-assisted " + section + ". Source: " + source.trim(),
            actor));
    return draft;
  }

  @Transactional
  public List<AssistedProgrammeOption> assistedProgrammeOptions(UUID applicationId) {
    requireDraft(requireApplication(applicationId));
    return programmeOptionsForCase(applicationId);
  }

  List<AssistedProgrammeOption> programmeOptionsForCase(UUID applicationId, List<UUID> ids) {
    return programmeOptionSnapshotRepository
        .findAllByApplicationIdAndProgrammeIdInAndDeletedAtIsNull(applicationId, ids)
        .stream()
        .map(this::assistedOption)
        .toList();
  }

  private List<AssistedProgrammeOption> programmeOptionsForCase(UUID applicationId) {
    return programmeOptionSnapshotRepository
        .findAllByApplicationIdAndDeletedAtIsNullOrderByProgrammeCodeAsc(applicationId)
        .stream()
        .map(this::assistedOption)
        .toList();
  }

  private AssistedProgrammeOption assistedOption(
      zw.ac.uz.emhare.admissions.domain.model.ApplicationProgrammeOptionSnapshot option) {
    return new AssistedProgrammeOption(
        option.getProgrammeId(),
        option.getProgrammeCode(),
        option.getProgrammeName(),
        option.getOwningAcademicUnitName(),
        option.getMinimumEntryOptionSelections(),
        option.getMaximumEntryOptionSelections(),
        entryOptions(option.getEntryOptionsJson()));
  }

  public record AssistedProgrammeOption(
      UUID id,
      String code,
      String name,
      String academicUnit,
      int minimumOptions,
      int maximumOptions,
      List<EntryOptionSnapshot> entryOptions) {}

  private Application requireOwnedApplication(UUID applicationId, UUID applicantUserId) {
    return requireOwner(requireApplication(applicationId), applicantUserId);
  }

  private Application requireOwner(Application application, UUID applicantUserId) {
    if (!application.getApplicant().getUserId().equals(applicantUserId)) {
      throw new IllegalArgumentException("Application not found.");
    }
    return application;
  }

  private Application lockOwnedDraft(UUID applicationId, UUID applicantUserId) {
    var application =
        applicationRepository
            .lockActiveApplication(applicationId)
            .orElseThrow(() -> new IllegalArgumentException("Application not found."));
    return requireDraft(requireOwner(application, applicantUserId));
  }

  private Application requireOwnedDraft(UUID applicationId, UUID applicantUserId) {
    return requireDraft(requireOwnedApplication(applicationId, applicantUserId));
  }

  private Application requireDraft(Application application) {
    if (application.getStatus() != ApplicationStatus.DRAFT) {
      throw new IllegalStateException("Submitted applications cannot be edited by the applicant.");
    }
    return application;
  }

  private Application requireApplication(UUID applicationId) {
    return applicationRepository
        .findById(applicationId)
        .filter(application -> !application.isDeleted())
        .orElseThrow(() -> new IllegalArgumentException("Application not found."));
  }

  private void invalidateDeclaration(Application application) {
    application.invalidateDeclaration();
    applicationRepository.save(application);
  }

  private void assertVersion(long actual, long expected, String recordName) {
    if (actual != expected)
      throw new IllegalStateException(recordName + " was changed. Refresh before retrying.");
  }
}
