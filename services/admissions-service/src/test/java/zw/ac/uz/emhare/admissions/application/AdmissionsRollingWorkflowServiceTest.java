package zw.ac.uz.emhare.admissions.application;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.ObjectMapper;
import zw.ac.uz.emhare.admissions.domain.model.AcademicRecommendation;
import zw.ac.uz.emhare.admissions.domain.model.AcademicRecommendationReviewStatus;
import zw.ac.uz.emhare.admissions.domain.model.AcademicReview;
import zw.ac.uz.emhare.admissions.domain.model.ApplicantQualificationSitting;
import zw.ac.uz.emhare.admissions.domain.model.Application;
import zw.ac.uz.emhare.admissions.domain.model.ApplicationClearance;
import zw.ac.uz.emhare.admissions.domain.model.ApplicationClearanceOutcome;
import zw.ac.uz.emhare.admissions.domain.model.ApplicationProgrammeChoice;
import zw.ac.uz.emhare.admissions.domain.model.ApplicationSection;
import zw.ac.uz.emhare.admissions.domain.model.ApplicationStatus;
import zw.ac.uz.emhare.admissions.domain.model.ProgrammeChoiceDecision;
import zw.ac.uz.emhare.admissions.domain.model.QualificationResultStatus;
import zw.ac.uz.emhare.admissions.domain.model.RecommendationOutcome;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.AcademicRecommendationRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.AcademicReviewRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.AdmissionOfferRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.AdmissionRequirementSetRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ApplicantQualificationSittingRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ApplicationClearanceRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ApplicationEvaluationRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ApplicationProgrammeChoiceRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ApplicationRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ApplicationSectionRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ApplicationStatusEventRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.OfferStatusEventRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ProgrammeChoiceDecisionRepository;
import zw.ac.uz.emhare.admissions.integration.AcademicSetupCatalogueClient;
import zw.ac.uz.emhare.admissions.integration.AdmissionsIntegrationOutboxService;
import zw.ac.uz.emhare.admissions.integration.CoreIdentityClient.CoreCurrentUserProfile;
import zw.ac.uz.emhare.admissions.integration.CoreIdentityClient.CoreUserSummary;

/** Regression coverage for the ADR-0014 rolling workflow. @author Tinashe K */
@ExtendWith(MockitoExtension.class)
class AdmissionsRollingWorkflowServiceTest {

  @Mock private ApplicationRepository applicationRepository;
  @Mock private ApplicationProgrammeChoiceRepository choiceRepository;
  @Mock private AdmissionRequirementSetRepository requirementSetRepository;
  @Mock private ApplicationEvaluationRepository evaluationRepository;
  @Mock private AcademicReviewRepository reviewRepository;
  @Mock private AcademicRecommendationRepository recommendationRepository;
  @Mock private ProgrammeChoiceDecisionRepository decisionRepository;
  @Mock private AdmissionOfferRepository offerRepository;
  @Mock private ApplicationStatusEventRepository applicationStatusEventRepository;
  @Mock private OfferStatusEventRepository offerStatusEventRepository;
  @Mock private QualificationEligibilityService eligibilityService;
  @Mock private AcademicSetupCatalogueClient academicSetupCatalogueClient;
  @Mock private AdmissionsIdentifierGenerator identifierGenerator;
  @Mock private AdmissionsDocumentService documentService;
  @Mock private ApplicationSectionRepository sectionRepository;
  @Mock private ApplicantQualificationSittingRepository qualificationRepository;
  @Mock private ApplicationClearanceRepository clearanceRepository;
  @Mock private AdmissionsIntegrationOutboxService outboxService;
  @Mock private ApplicationDuplicateCheckService duplicateCheckService;
  @Mock private ProgrammeReassignmentService reassignmentService;

  @Mock
  private zw.ac.uz.emhare.admissions.infrastructure.persistence.ProgrammeReassignmentEventRepository
      routingEventRepository;

  private AdmissionsRollingWorkflowService service;

  @BeforeEach
  void setUp() {
    service =
        new AdmissionsRollingWorkflowService(
            applicationRepository,
            choiceRepository,
            reviewRepository,
            recommendationRepository,
            decisionRepository,
            offerRepository,
            applicationStatusEventRepository,
            offerStatusEventRepository,
            academicSetupCatalogueClient,
            identifierGenerator,
            new ObjectMapper(),
            Clock.fixed(Instant.parse("2026-08-12T08:00:00Z"), ZoneOffset.UTC),
            documentService,
            sectionRepository,
            qualificationRepository,
            clearanceRepository,
            outboxService,
            duplicateCheckService,
            routingEventRepository);
  }

  private CoreCurrentUserProfile decisionMaker(UUID actor) {
    return new CoreCurrentUserProfile(
        new CoreUserSummary(actor, actor, "staff", "staff@example.test", "Staff", "ACTIVE"),
        List.of(),
        List.of(),
        List.of("ADMISSIONS_DECISION_MAKE"),
        true);
  }

  @Test
  void decide_shouldOpenAndPersistNextEligibleChoice_whenHigherPreferenceIsRejected() {
    UUID applicationId = UUID.randomUUID();
    UUID rejectedChoiceId = UUID.randomUUID();
    UUID nextChoiceId = UUID.randomUUID();
    UUID actorUserId = UUID.randomUUID();
    Application application = mock(Application.class);
    ApplicationProgrammeChoice rejectedChoice = mock(ApplicationProgrammeChoice.class);
    ApplicationProgrammeChoice nextChoice = mock(ApplicationProgrammeChoice.class);
    AcademicReview rejectedReview = mock(AcademicReview.class);
    AcademicReview nextReview = mock(AcademicReview.class);
    AcademicRecommendation recommendation = mock(AcademicRecommendation.class);

    when(applicationRepository.lockActiveApplication(applicationId))
        .thenReturn(Optional.of(application));
    when(application.getId()).thenReturn(applicationId);
    when(application.getStatus()).thenReturn(ApplicationStatus.UNDER_ACADEMIC_REVIEW);
    when(choiceRepository.findById(rejectedChoiceId)).thenReturn(Optional.of(rejectedChoice));
    when(rejectedChoice.getApplication()).thenReturn(application);
    when(nextChoice.getApplication()).thenReturn(application);
    when(nextChoice.getId()).thenReturn(nextChoiceId);
    when(reviewRepository.findByApplicationIdAndProgrammeChoiceIdAndDeletedAtIsNull(
            applicationId, rejectedChoiceId))
        .thenReturn(Optional.of(rejectedReview));
    when(reviewRepository.findByApplicationIdAndProgrammeChoiceIdAndDeletedAtIsNull(
            applicationId, nextChoiceId))
        .thenReturn(Optional.of(nextReview));
    when(rejectedReview.getId()).thenReturn(UUID.randomUUID());
    when(recommendationRepository.findByAcademicReviewIdAndReviewStatusAndDeletedAtIsNull(
            rejectedReview.getId(), AcademicRecommendationReviewStatus.PENDING))
        .thenReturn(Optional.of(recommendation));
    when(recommendation.getRecommendation()).thenReturn(RecommendationOutcome.RECOMMEND_REJECT);
    when(decisionRepository.saveAndFlush(any(ProgrammeChoiceDecision.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));
    when(choiceRepository.findAllByApplicationIdOrderByChoiceRankAsc(applicationId))
        .thenReturn(List.of(nextChoice));
    when(nextChoice.isUndecided()).thenReturn(true);

    service.decide(
        applicationId,
        rejectedChoiceId,
        "REJECT",
        "The applicant does not meet the programme-specific expectations.",
        decisionMaker(actorUserId));

    verify(nextChoice).enterAcademicReview();
    verify(choiceRepository).saveAndFlush(nextChoice);
  }

  @Test
  void returnRecommendation_shouldReopenReviewForARevisedRecommendation() {
    UUID applicationId = UUID.randomUUID();
    UUID choiceId = UUID.randomUUID();
    UUID actorUserId = UUID.randomUUID();
    Application application = mock(Application.class);
    ApplicationProgrammeChoice choice = mock(ApplicationProgrammeChoice.class);
    AcademicReview review = mock(AcademicReview.class);
    AcademicRecommendation recommendation = mock(AcademicRecommendation.class);

    when(applicationRepository.lockActiveApplication(applicationId))
        .thenReturn(Optional.of(application));
    when(application.getId()).thenReturn(applicationId);
    when(choiceRepository.findById(choiceId)).thenReturn(Optional.of(choice));
    when(choice.getApplication()).thenReturn(application);
    when(reviewRepository.findByApplicationIdAndProgrammeChoiceIdAndDeletedAtIsNull(
            applicationId, choiceId))
        .thenReturn(Optional.of(review));
    when(review.getId()).thenReturn(UUID.randomUUID());
    when(recommendationRepository.findByAcademicReviewIdAndReviewStatusAndDeletedAtIsNull(
            review.getId(), AcademicRecommendationReviewStatus.PENDING))
        .thenReturn(Optional.of(recommendation));

    service.returnRecommendation(
        applicationId,
        choiceId,
        "The recommendation needs clearer evidence from the submitted qualifications.",
        decisionMaker(actorUserId));

    verify(recommendation)
        .returnForReconsideration(
            actorUserId,
            "The recommendation needs clearer evidence from the submitted qualifications.",
            Instant.parse("2026-08-12T08:00:00Z"));
    verify(review).returnForReconsideration();
    verify(recommendationRepository).save(recommendation);
    verify(reviewRepository).saveAndFlush(review);
  }

  @Test
  void advance_shouldAutomaticallyClearAReadySubmittedApplicationWithDuplicateEvidence() {
    UUID applicationId = UUID.randomUUID();
    UUID actorUserId = UUID.randomUUID();
    Application application = mock(Application.class);
    ApplicationSection requiredSection = mock(ApplicationSection.class);
    ApplicantQualificationSitting qualification = mock(ApplicantQualificationSitting.class);
    var duplicateResult =
        new ApplicationDuplicateCheckService.DuplicateCheckResult(
            true, "Identity and application checks passed.");

    when(applicationRepository.lockActiveApplication(applicationId))
        .thenReturn(Optional.of(application));
    when(application.getId()).thenReturn(applicationId);
    when(application.getStatus()).thenReturn(ApplicationStatus.SUBMITTED);
    when(application.canEnterReview()).thenReturn(true);
    when(duplicateCheckService.check(application)).thenReturn(duplicateResult);
    when(documentService.isReadyForReview(application)).thenReturn(true);
    when(sectionRepository.findAllByApplicationIdAndDeletedAtIsNullOrderBySortOrderAsc(
            applicationId))
        .thenReturn(List.of(requiredSection));
    when(requiredSection.isRequired()).thenReturn(true);
    when(requiredSection.isComplete()).thenReturn(true);
    when(qualificationRepository.findAllByApplicationIdAndDeletedAtIsNullOrderByYearWrittenDesc(
            applicationId))
        .thenReturn(List.of(qualification));
    when(qualification.getVerificationStatus()).thenReturn(QualificationResultStatus.VERIFIED);
    when(clearanceRepository.findByApplicationIdAndOutcomeAndDeletedAtIsNull(
            applicationId, ApplicationClearanceOutcome.CONFIRMED))
        .thenReturn(Optional.empty(), Optional.of(mock(ApplicationClearance.class)));

    service.advance(applicationId, actorUserId);
    service.advance(applicationId, actorUserId);

    verify(application, org.mockito.Mockito.times(2))
        .moveToUnderReview(actorUserId, "Application entered rolling admissions processing.");
    verify(clearanceRepository).save(any(ApplicationClearance.class));
    verify(outboxService, org.mockito.Mockito.times(2))
        .enqueueVerificationDecisionNotification(application);
  }

  @Test
  void advance_shouldKeepSubmittedApplicationBlocked_whenDuplicateChecksFail() {
    UUID applicationId = UUID.randomUUID();
    Application application = mock(Application.class);
    when(applicationRepository.lockActiveApplication(applicationId))
        .thenReturn(Optional.of(application));
    when(application.getStatus()).thenReturn(ApplicationStatus.SUBMITTED);
    when(duplicateCheckService.check(application))
        .thenReturn(
            new ApplicationDuplicateCheckService.DuplicateCheckResult(
                false, "Duplicate application found."));

    service.advance(applicationId, UUID.randomUUID());

    verify(application, org.mockito.Mockito.never()).moveToUnderReview(any(), any());
  }

  @Test
  void advance_shouldIgnoreApplicationsOutsideAutomaticRollingStages() {
    UUID applicationId = UUID.randomUUID();
    Application application = mock(Application.class);
    when(applicationRepository.lockActiveApplication(applicationId))
        .thenReturn(Optional.of(application));
    when(application.getStatus()).thenReturn(ApplicationStatus.OFFERED);

    service.advance(applicationId, UUID.randomUUID());

    verify(duplicateCheckService, org.mockito.Mockito.never()).check(application);
  }

  @Test
  void openAssignedProgramme_shouldOpenFacultySelectionForAVerifiedApplication() {
    UUID actor = UUID.randomUUID();
    Application application = mock(Application.class);
    ApplicationProgrammeChoice assigned = assignedChoice(application);
    when(application.readyForAssignedProgrammeReview()).thenReturn(true);
    when(application.getStatus())
        .thenReturn(ApplicationStatus.REJECTED, ApplicationStatus.UNDER_ACADEMIC_REVIEW);
    when(application.getStatusReason()).thenReturn("Faculty selection opened.");
    when(reviewRepository.findByApplicationIdAndProgrammeChoiceIdAndDeletedAtIsNull(any(), any()))
        .thenReturn(Optional.of(mock(AcademicReview.class)));

    org.assertj.core.api.Assertions.assertThat(
            service.openAssignedProgramme(application, assigned, actor))
        .isTrue();

    verify(assigned).enterAcademicReview();
    verify(choiceRepository).saveAndFlush(assigned);
    verify(application)
        .enterAssignedProgrammeReview(
            "Faculty selection opened for Admissions-assigned programme CS01.");
    var event =
        org.mockito.ArgumentCaptor.forClass(
            zw.ac.uz.emhare.admissions.domain.model.ApplicationStatusEvent.class);
    verify(applicationStatusEventRepository).save(event.capture());
    org.assertj.core.api.Assertions.assertThat(event.getValue().getChangedByUserId())
        .isEqualTo(actor);
  }

  @Test
  void openAssignedProgramme_shouldWaitForVerificationAndRejectApplicantChoices() {
    Application application = mock(Application.class);
    ApplicationProgrammeChoice assigned = assignedChoice(application);
    when(application.readyForAssignedProgrammeReview()).thenReturn(false);

    org.assertj.core.api.Assertions.assertThat(
            service.openAssignedProgramme(application, assigned, UUID.randomUUID()))
        .isFalse();
    verify(assigned, org.mockito.Mockito.never()).enterAcademicReview();

    ApplicationProgrammeChoice applicantChoice = mock(ApplicationProgrammeChoice.class);
    when(applicantChoice.getChoiceSource())
        .thenReturn(zw.ac.uz.emhare.admissions.domain.model.ProgrammeChoiceSource.APPLICANT_CHOICE);
    org.junit.jupiter.api.Assertions.assertThrows(
        IllegalArgumentException.class,
        () -> service.openAssignedProgramme(application, applicantChoice, UUID.randomUUID()));
  }

  @Test
  void advance_shouldOpenAnAssignedProgrammeOnceVerificationClears() {
    UUID applicationId = UUID.randomUUID();
    Application application = mock(Application.class);
    ApplicationProgrammeChoice superseded =
        mock(ApplicationProgrammeChoice.class); // rejected earlier
    ApplicationProgrammeChoice assigned = assignedChoice(application);
    when(applicationRepository.lockActiveApplication(applicationId))
        .thenReturn(Optional.of(application));
    when(application.getId()).thenReturn(applicationId);
    when(application.getStatus()).thenReturn(ApplicationStatus.UNDER_REVIEW);
    when(application.permitsEligibilityEvaluation()).thenReturn(true);
    when(application.canEnterReview()).thenReturn(true);
    when(choiceRepository.findAllByApplicationIdOrderByChoiceRankAsc(applicationId))
        .thenReturn(List.of(superseded, assigned));
    when(reviewRepository.findByApplicationIdAndProgrammeChoiceIdAndDeletedAtIsNull(any(), any()))
        .thenReturn(Optional.of(mock(AcademicReview.class)));

    service.advance(applicationId, UUID.randomUUID());

    verify(superseded, org.mockito.Mockito.never()).enterAcademicReview();
    verify(assigned).enterAcademicReview();
    verify(application).enterAcademicReview("Faculty selection opened for 1 programme.");
  }

  private static ApplicationProgrammeChoice assignedChoice(Application application) {
    ApplicationProgrammeChoice assigned = mock(ApplicationProgrammeChoice.class);
    org.mockito.Mockito.lenient().when(assigned.getApplication()).thenReturn(application);
    org.mockito.Mockito.lenient().when(assigned.getId()).thenReturn(UUID.randomUUID());
    org.mockito.Mockito.lenient().when(assigned.getChoiceRank()).thenReturn(3);
    org.mockito.Mockito.lenient().when(assigned.isUndecided()).thenReturn(true);
    org.mockito.Mockito.lenient().when(assigned.getProgrammeCode()).thenReturn("CS01");
    org.mockito.Mockito.lenient()
        .when(assigned.getChoiceStatus())
        .thenReturn(zw.ac.uz.emhare.admissions.domain.model.ProgrammeChoiceStatus.PENDING);
    org.mockito.Mockito.lenient()
        .when(assigned.getChoiceSource())
        .thenReturn(
            zw.ac.uz.emhare.admissions.domain.model.ProgrammeChoiceSource.ADMISSIONS_REASSIGNMENT);
    return assigned;
  }
}
