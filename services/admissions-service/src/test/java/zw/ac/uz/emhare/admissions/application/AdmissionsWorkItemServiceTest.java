package zw.ac.uz.emhare.admissions.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import zw.ac.uz.emhare.admissions.domain.model.AcademicRecommendation;
import zw.ac.uz.emhare.admissions.domain.model.AcademicRecommendationReviewStatus;
import zw.ac.uz.emhare.admissions.domain.model.AcademicReview;
import zw.ac.uz.emhare.admissions.domain.model.Application;
import zw.ac.uz.emhare.admissions.domain.model.ApplicationProgrammeChoice;
import zw.ac.uz.emhare.admissions.domain.model.ApplicationStatus;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.AcademicRecommendationRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.AcademicReviewRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.AdmissionOfferRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ApplicationProgrammeChoiceRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ApplicationRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ApplicationStatusEventRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.OfferConditionRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.OfferDocumentVersionRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.OfferPublicationRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.OfferResponseRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ProgrammeChoiceDecisionRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ProgrammeReassignmentEventRepository;
import zw.ac.uz.emhare.admissions.integration.CoreIdentityClient.CoreCurrentUserProfile;
import zw.ac.uz.emhare.admissions.integration.CoreIdentityClient.CoreRoleAssignmentSummary;
import zw.ac.uz.emhare.admissions.integration.CoreIdentityClient.CoreUserSummary;

/** Action-level usability regressions for the unified Admissions case. @author Tinashe K */
@ExtendWith(MockitoExtension.class)
class AdmissionsWorkItemServiceTest {

  @Mock private ApplicationRepository applicationRepository;
  @Mock private ApplicationProgrammeChoiceRepository choiceRepository;
  @Mock private AcademicReviewRepository reviewRepository;
  @Mock private AcademicRecommendationRepository recommendationRepository;
  @Mock private ProgrammeChoiceDecisionRepository decisionRepository;
  @Mock private AdmissionOfferRepository offerRepository;
  @Mock private OfferConditionRepository conditionRepository;
  @Mock private OfferResponseRepository responseRepository;
  @Mock private OfferDocumentVersionRepository documentVersionRepository;
  @Mock private OfferPublicationRepository publicationRepository;
  @Mock private ApplicationStatusEventRepository statusEventRepository;
  @Mock private ProgrammeReassignmentEventRepository reassignmentEventRepository;
  @Mock private ApplicantApplicationWorkspaceService workspaceService;
  @Mock private AdmissionsApplicationWorkflowProgressService progressService;
  @Mock private ApplicationDuplicateCheckService duplicateCheckService;

  private AdmissionsWorkItemService service;

  @BeforeEach
  void setUp() {
    service =
        new AdmissionsWorkItemService(
            applicationRepository,
            choiceRepository,
            reviewRepository,
            recommendationRepository,
            decisionRepository,
            offerRepository,
            conditionRepository,
            responseRepository,
            documentVersionRepository,
            publicationRepository,
            statusEventRepository,
            reassignmentEventRepository,
            workspaceService,
            progressService,
            duplicateCheckService,
            mock(zw.ac.uz.emhare.admissions.integration.AcademicSetupCatalogueClient.class));
  }

  @Test
  void
      availableActions_shouldAllowDecisionAndReturnForCurrentChoice_whenEarlierChoiceWasRejected() {
    UUID currentChoiceId = UUID.randomUUID();
    Application application = mock(Application.class);
    ApplicationProgrammeChoice currentChoice = mock(ApplicationProgrammeChoice.class);
    AcademicReview review = mock(AcademicReview.class);
    AcademicRecommendation recommendation = mock(AcademicRecommendation.class);

    when(review.getProgrammeChoice()).thenReturn(currentChoice);
    when(currentChoice.getId()).thenReturn(currentChoiceId);
    when(recommendation.getReviewStatus()).thenReturn(AcademicRecommendationReviewStatus.PENDING);
    when(decisionRepository.existsByProgrammeChoiceIdAndDeletedAtIsNull(currentChoiceId))
        .thenReturn(false, true);

    List<String> actions =
        availableActions(application, review, recommendation, admissionsOfficerProfile());

    assertThat(actions).contains("RECORD_ADMISSION_DECISION", "RETURN_ACADEMIC_RECOMMENDATION");
    assertThat(availableActions(application, review, recommendation, admissionsOfficerProfile()))
        .doesNotContain("RECORD_ADMISSION_DECISION", "RETURN_ACADEMIC_RECOMMENDATION");
  }

  @Test
  void availableActions_shouldOfferOneRevisedRecommendationAction_whenAdmissionsReturnsTheReview() {
    UUID academicUnitId = UUID.randomUUID();
    Application application = mock(Application.class);
    AcademicReview review = mock(AcademicReview.class);
    AcademicRecommendation returnedRecommendation = mock(AcademicRecommendation.class);

    when(review.canRecordRecommendation(any())).thenReturn(true);
    when(review.getRecommendationAcademicUnitId()).thenReturn(academicUnitId);
    when(returnedRecommendation.getReviewStatus())
        .thenReturn(AcademicRecommendationReviewStatus.RETURNED);

    List<String> actions =
        availableActions(
            application, review, returnedRecommendation, academicReviewerProfile(academicUnitId));

    assertThat(actions).containsExactly("RECORD_ACADEMIC_RECOMMENDATION");
  }

  @Test
  void caseBlockers_shouldSurfaceFailedDuplicateEvidenceForSubmittedApplication() {
    Application application = mock(Application.class);
    when(application.getStatus()).thenReturn(ApplicationStatus.SUBMITTED);
    when(duplicateCheckService.check(application))
        .thenReturn(
            new ApplicationDuplicateCheckService.DuplicateCheckResult(
                false, "Duplicate intake application found."));

    assertThat(caseBlockers(application)).containsExactly("Duplicate intake application found.");
  }

  @Test
  void caseBlockers_shouldStayClearWhenSubmittedDuplicateChecksPass() {
    Application application = mock(Application.class);
    when(application.getStatus()).thenReturn(ApplicationStatus.SUBMITTED);
    when(duplicateCheckService.check(application))
        .thenReturn(
            new ApplicationDuplicateCheckService.DuplicateCheckResult(true, "Checks passed."));

    assertThat(caseBlockers(application)).isEmpty();
  }

  @Test
  void caseBlockers_shouldSkipDuplicateChecksOutsideSubmittedStatus() {
    Application application = mock(Application.class);
    when(application.getStatus()).thenReturn(ApplicationStatus.UNDER_REVIEW);

    assertThat(caseBlockers(application)).isEmpty();
  }

  @Test
  void availableActions_shouldCoverNoAccessEligibilityAndUndecidedRecommendationPaths() {
    Application application = mock(Application.class);
    ApplicationProgrammeChoice choice = mock(ApplicationProgrammeChoice.class);
    AcademicReview review = mock(AcademicReview.class);
    UUID applicationId = UUID.randomUUID();
    UUID academicUnitId = UUID.randomUUID();
    when(review.getRecommendationAcademicUnitId()).thenReturn(academicUnitId);
    when(review.canRecordRecommendation(any())).thenReturn(true);

    assertThat(availableActions(application, null, null, noAccessProfile())).isEmpty();
    assertThat(availableActions(application, review, null, academicReviewerProfile(academicUnitId)))
        .containsExactly("RECORD_ACADEMIC_RECOMMENDATION");
    assertThat(availableActions(application, null, null, eligibilityProfile())).isEmpty();
  }

  @Test
  void
      availableActions_shouldNotReopenPendingAcademicRecommendationOrDecideWithoutRecommendation() {
    UUID academicUnitId = UUID.randomUUID();
    Application application = mock(Application.class);
    AcademicReview review = mock(AcademicReview.class);
    AcademicRecommendation pendingRecommendation = mock(AcademicRecommendation.class);
    when(review.canRecordRecommendation(any())).thenReturn(true);
    when(review.getRecommendationAcademicUnitId()).thenReturn(academicUnitId);
    when(pendingRecommendation.getReviewStatus())
        .thenReturn(AcademicRecommendationReviewStatus.PENDING);

    assertThat(
            availableActions(
                application,
                review,
                pendingRecommendation,
                academicReviewerProfile(academicUnitId)))
        .doesNotContain("RECORD_ACADEMIC_RECOMMENDATION");
    assertThat(availableActions(application, review, null, admissionsOfficerProfile()))
        .doesNotContain("RECORD_ADMISSION_DECISION");
  }

  @SuppressWarnings("unchecked")
  private List<String> availableActions(
      Application application,
      AcademicReview review,
      AcademicRecommendation recommendation,
      CoreCurrentUserProfile profile) {
    ApplicationProgrammeChoice choice =
        review == null || review.getProgrammeChoice() == null
            ? mock(ApplicationProgrammeChoice.class)
            : review.getProgrammeChoice();
    return (List<String>)
        ReflectionTestUtils.invokeMethod(
            service, "choiceActions", application, choice, review, recommendation, null, profile);
  }

  @Test
  void choiceActions_offerReversalOnlyForARejectedProgrammeBeforeAnOffer() {
    Application application = mock(Application.class);
    ApplicationProgrammeChoice choice = mock(ApplicationProgrammeChoice.class);
    when(application.permitsRejectionReversal()).thenReturn(true, false);
    when(choice.getChoiceStatus())
        .thenReturn(
            zw.ac.uz.emhare.admissions.domain.model.ProgrammeChoiceStatus.REJECTED,
            zw.ac.uz.emhare.admissions.domain.model.ProgrammeChoiceStatus.REJECTED,
            zw.ac.uz.emhare.admissions.domain.model.ProgrammeChoiceStatus.REJECTED,
            zw.ac.uz.emhare.admissions.domain.model.ProgrammeChoiceStatus.UNDER_ACADEMIC_REVIEW);
    var reverser =
        new CoreCurrentUserProfile(
            activeUser(), List.of(), List.of(), List.of("ADMISSIONS_DECISION_REVERSE"), true);

    assertThat(choiceActions(application, choice, null, reverser))
        .containsExactly("REVERSE_PROGRAMME_REJECTION");
    assertThat(choiceActions(application, choice, null, reverser)).isEmpty();
    assertThat(
            (List<?>)
                ReflectionTestUtils.invokeMethod(
                    service,
                    "choiceActions",
                    application,
                    choice,
                    null,
                    null,
                    mock(zw.ac.uz.emhare.admissions.domain.model.AdmissionOffer.class),
                    reverser))
        .isEmpty();
    assertThat(choiceActions(application, choice, null, reverser)).isEmpty();
    assertThat(choiceActions(application, choice, null, noAccessProfile())).isEmpty();
  }

  @SuppressWarnings("unchecked")
  private List<String> choiceActions(
      Application application,
      ApplicationProgrammeChoice choice,
      AcademicRecommendation recommendation,
      CoreCurrentUserProfile profile) {
    return (List<String>)
        ReflectionTestUtils.invokeMethod(
            service, "choiceActions", application, choice, null, recommendation, null, profile);
  }

  @SuppressWarnings("unchecked")
  private List<String> caseBlockers(Application application) {
    return (List<String>)
        ReflectionTestUtils.invokeMethod(service, "caseBlockers", application, null);
  }

  @org.junit.jupiter.params.ParameterizedTest
  @org.junit.jupiter.params.provider.ValueSource(
      strings = {
        "ADMISSIONS_CASE_READ",
        "ADMISSIONS_APPLICATION_REVIEW",
        "ADMISSIONS_DECISION_MAKE"
      })
  void queueIncludesApplicantPhoneOnlyForCaseReaders(String permission) {
    var application = mock(Application.class, org.mockito.Mockito.RETURNS_DEEP_STUBS);
    var applicationId = UUID.randomUUID();
    when(application.getId()).thenReturn(applicationId);
    when(application.getStatus()).thenReturn(ApplicationStatus.DRAFT);
    org.mockito.Mockito.lenient()
        .when(application.getApplicant().getPrimaryPhone())
        .thenReturn("+263771234567");
    when(applicationRepository.findAll(
            any(org.springframework.data.jpa.domain.Specification.class),
            any(org.springframework.data.domain.Pageable.class)))
        .thenReturn(new org.springframework.data.domain.PageImpl<>(List.of(application)));
    when(progressService.progress(applicationId))
        .thenReturn(new AdmissionsApplicationWorkflowProgress("DRAFT", List.of()));
    var profile =
        new CoreCurrentUserProfile(activeUser(), List.of(), List.of(), List.of(permission), true);
    var page = service.list(null, null, null, null, null, null, null, 0, 25, profile);
    assertThat(page.content().getFirst().primaryPhone())
        .isEqualTo(permission.equals("ADMISSIONS_DECISION_MAKE") ? null : "+263771234567");
  }

  private CoreCurrentUserProfile admissionsOfficerProfile() {
    return new CoreCurrentUserProfile(
        activeUser(), List.of(), List.of(), List.of("ADMISSIONS_DECISION_MAKE"), true);
  }

  private CoreCurrentUserProfile academicReviewerProfile(UUID academicUnitId) {
    return new CoreCurrentUserProfile(
        activeUser(),
        List.of(
            new CoreRoleAssignmentSummary(
                UUID.randomUUID(),
                UUID.randomUUID(),
                "ACADEMIC_UNIT_STAFF",
                "Academic Unit Staff",
                academicUnitId)),
        List.of(),
        List.of("ADMISSIONS_ACADEMIC_UNIT_RECOMMEND"),
        true);
  }

  private CoreCurrentUserProfile noAccessProfile() {
    return new CoreCurrentUserProfile(activeUser(), List.of(), List.of(), List.of(), true);
  }

  private CoreCurrentUserProfile eligibilityProfile() {
    return new CoreCurrentUserProfile(
        activeUser(), List.of(), List.of(), List.of("ADMISSIONS_ELIGIBILITY_REVIEW"), true);
  }

  private CoreUserSummary activeUser() {
    return new CoreUserSummary(
        UUID.randomUUID(),
        UUID.randomUUID(),
        "staff@example.test",
        "staff@example.test",
        "Admissions Staff",
        "ACTIVE");
  }
}
