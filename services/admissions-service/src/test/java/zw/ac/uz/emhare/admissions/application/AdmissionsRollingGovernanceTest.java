package zw.ac.uz.emhare.admissions.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.ObjectMapper;
import zw.ac.uz.emhare.admissions.domain.model.*;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.*;
import zw.ac.uz.emhare.admissions.integration.AcademicSetupCatalogueClient;
import zw.ac.uz.emhare.admissions.integration.AcademicSetupCatalogueClient.*;
import zw.ac.uz.emhare.admissions.integration.AdmissionsIntegrationOutboxService;
import zw.ac.uz.emhare.admissions.integration.CoreIdentityClient.*;

/**
 * Real-aggregate coverage of rolling clearance, recommendations and decisions. @author Tinashe K
 */
@ExtendWith(MockitoExtension.class)
class AdmissionsRollingGovernanceTest {
  private static final Instant NOW = Instant.parse("2026-08-12T08:00:00Z");
  private static final String REASON = "Verified evidence supports this decision.";
  @Mock private ApplicationRepository applications;
  @Mock private ApplicationProgrammeChoiceRepository choices;
  @Mock private AdmissionRequirementSetRepository requirements;
  @Mock private ApplicationEvaluationRepository evaluations;
  @Mock private AcademicReviewRepository reviews;
  @Mock private AcademicRecommendationRepository recommendations;
  @Mock private ProgrammeChoiceDecisionRepository decisions;
  @Mock private AdmissionOfferRepository offers;
  @Mock private ApplicationStatusEventRepository applicationEvents;
  @Mock private OfferStatusEventRepository offerEvents;
  @Mock private QualificationEligibilityService eligibility;
  @Mock private AcademicSetupCatalogueClient academic;
  @Mock private AdmissionsIdentifierGenerator identifiers;
  @Mock private AdmissionsDocumentService documents;
  @Mock private ApplicationSectionRepository sections;
  @Mock private ApplicantQualificationSittingRepository qualifications;
  @Mock private ApplicationClearanceRepository clearances;
  @Mock private AdmissionsIntegrationOutboxService outbox;
  @Mock private ApplicationDuplicateCheckService duplicates;

  @Mock
  private zw.ac.uz.emhare.admissions.infrastructure.persistence.ProgrammeReassignmentEventRepository
      routingEvents;

  @Mock private ProgrammeReassignmentService reassignments;
  private AdmissionsRollingWorkflowService service;
  private final UUID actor = UUID.randomUUID();
  private final UUID unit = UUID.randomUUID();
  private ApplicationType type;
  private Application application;
  private List<ApplicationProgrammeChoice> programmeChoices;

  @BeforeEach
  void setUp() {
    service =
        new AdmissionsRollingWorkflowService(
            applications,
            choices,
            reviews,
            recommendations,
            decisions,
            offers,
            applicationEvents,
            offerEvents,
            academic,
            identifiers,
            new ObjectMapper(),
            Clock.fixed(NOW, ZoneOffset.UTC),
            documents,
            sections,
            qualifications,
            clearances,
            outbox,
            duplicates,
            routingEvents);
    type = identified(new ApplicationType("UNDERGRAD", "Undergraduate", false, false));
    application = newApplication(false);
    programmeChoices = new ArrayList<>();
    lenient()
        .when(applications.lockActiveApplication(application.getId()))
        .thenReturn(Optional.of(application));
    lenient()
        .when(choices.findAllByApplicationIdOrderByChoiceRankAsc(application.getId()))
        .thenAnswer(invocation -> programmeChoices);
    lenient()
        .when(reviews.saveAndFlush(any()))
        .thenAnswer(invocation -> identified(invocation.getArgument(0)));
    lenient()
        .when(decisions.saveAndFlush(any()))
        .thenAnswer(invocation -> identified(invocation.getArgument(0)));
    lenient()
        .when(offers.saveAndFlush(any()))
        .thenAnswer(invocation -> identified(invocation.getArgument(0)));
  }

  @Test
  void advanceClearsVerifiedEvidenceAndPersistsDuplicateEvidenceOnce() {
    application.submit(REASON);
    hierarchy(choice(null));
    var second = choice(null);
    hierarchy(second);
    readyEvidence();
    service.advance(application.getId(), actor);
    service.advance(application.getId(), actor);
    assertThat(application.getStatus()).isEqualTo(ApplicationStatus.UNDER_ACADEMIC_REVIEW);
    assertThat(second.getChoiceStatus()).isEqualTo(ProgrammeChoiceStatus.UNDER_ACADEMIC_REVIEW);
    assertThat(application.getStatusReason())
        .isEqualTo("Faculty selection opened for 2 programmes.");
    verifyNoInteractions(requirements, eligibility, evaluations, reassignments);
    verify(reviews, org.mockito.Mockito.times(2)).saveAndFlush(any());
    ArgumentCaptor<ApplicationClearance> capture =
        ArgumentCaptor.forClass(ApplicationClearance.class);
    verify(clearances).save(capture.capture());
    assertThat(capture.getValue().getOutcome()).isEqualTo(ApplicationClearanceOutcome.CONFIRMED);
    verify(outbox).enqueueVerificationDecisionNotification(application);
    verify(applicationEvents, org.mockito.Mockito.times(2)).save(any());
  }

  @ParameterizedTest
  @ValueSource(
      strings = {"duplicate", "payment", "documents", "section", "noQualifications", "unverified"})
  void advanceKeepsIncompleteEvidenceAtSubmittedWithoutSideEffects(String blocker) {
    if (blocker.equals("payment")) {
      application = newApplication(true);
      when(applications.lockActiveApplication(application.getId()))
          .thenReturn(Optional.of(application));
    }
    application.submit(REASON);
    readyEvidence();
    switch (blocker) {
      case "duplicate" ->
          when(duplicates.check(application))
              .thenReturn(
                  new ApplicationDuplicateCheckService.DuplicateCheckResult(
                      false, "Duplicate identity."));
      case "documents" -> when(documents.isReadyForReview(application)).thenReturn(false);
      case "section" ->
          when(sections.findAllByApplicationIdAndDeletedAtIsNullOrderBySortOrderAsc(
                  application.getId()))
              .thenReturn(List.of(section(true, false)));
      case "noQualifications" ->
          when(qualifications.findAllByApplicationIdAndDeletedAtIsNullOrderByYearWrittenDesc(
                  application.getId()))
              .thenReturn(List.of());
      case "unverified" ->
          when(qualifications.findAllByApplicationIdAndDeletedAtIsNullOrderByYearWrittenDesc(
                  application.getId()))
              .thenReturn(
                  List.of(
                      new ApplicantQualificationSitting(
                          application, QualificationLevel.A_LEVEL, null, "01", "02", 2025)));
      default -> {}
    }
    service.advance(application.getId(), actor);
    assertThat(application.getStatus()).isEqualTo(ApplicationStatus.SUBMITTED);
    verifyNoInteractions(clearances, applicationEvents, outbox);
  }

  @Test
  void advancePreservesExistingClearanceWhileIgnoringOptionalIncompleteSections() {
    application.submit(REASON);
    hierarchy(choice(null));
    hierarchy(choice(null));
    readyEvidence();
    when(sections.findAllByApplicationIdAndDeletedAtIsNullOrderBySortOrderAsc(application.getId()))
        .thenReturn(List.of(section(false, false), section(true, true)));
    when(clearances.findByApplicationIdAndOutcomeAndDeletedAtIsNull(
            application.getId(), ApplicationClearanceOutcome.CONFIRMED))
        .thenReturn(
            Optional.of(
                new ApplicationClearance(application, actor, REASON, "Checks passed.", NOW)));
    service.advance(application.getId(), actor);
    assertThat(application.getStatus()).isEqualTo(ApplicationStatus.UNDER_ACADEMIC_REVIEW);
    verify(clearances, never()).save(any());
  }

  @ParameterizedTest
  @org.junit.jupiter.params.provider.EnumSource(EvaluationStatus.class)
  void resumeClearedApplicationWithLegacyEvaluation(EvaluationStatus status) {
    underReview();
    var first = choice(status);
    hierarchy(first);
    service.advance(application.getId(), actor);
    assertThat(first.getChoiceStatus()).isEqualTo(ProgrammeChoiceStatus.UNDER_ACADEMIC_REVIEW);
    verifyNoInteractions(requirements, evaluations, eligibility);
  }

  @Test
  void advanceDoesNotReevaluateEligibleChoiceOrOpenAnotherActiveReview() {
    underReview();
    ApplicationProgrammeChoice choice = choice(EvaluationStatus.ELIGIBLE);
    when(reviews.findAllByApplicationIdAndDeletedAtIsNullOrderByCreatedAtDesc(application.getId()))
        .thenReturn(List.of(review(choice)));
    service.advance(application.getId(), actor);
    assertThat(application.getStatus()).isEqualTo(ApplicationStatus.UNDER_REVIEW);
    verifyNoInteractions(requirements, eligibility, academic);
  }

  @ParameterizedTest
  @ValueSource(strings = {"COMPLETED", "CANCELLED"})
  void advanceIgnoresClosedHistoricalReviews(String status) {
    underReview();
    ApplicationProgrammeChoice choice = choice(EvaluationStatus.CONDITIONALLY_ELIGIBLE);
    AcademicReview previous = review(choice);
    if (status.equals("COMPLETED")) {
      previous.claim(actor, NOW, 0);
      previous.markRecommended(actor, 0);
      previous.complete(NOW);
    } else previous.cancel(NOW);
    when(reviews.findAllByApplicationIdAndDeletedAtIsNullOrderByCreatedAtDesc(application.getId()))
        .thenReturn(List.of(previous));
    hierarchy(choice);
    service.advance(application.getId(), actor);
    assertThat(application.getStatus()).isEqualTo(ApplicationStatus.UNDER_ACADEMIC_REVIEW);
    verify(reviews).saveAndFlush(any());
  }

  @ParameterizedTest
  @ValueSource(
      strings = {"nullProfile", "nullUser", "inactive", "nullRoles", "wrongRole", "wrongUnit"})
  void recommendationRequiresActiveExactAcademicUnitAssignment(String invalidScope) {
    ApplicationProgrammeChoice choice = choice(EvaluationStatus.ELIGIBLE);
    AcademicReview review = review(choice);
    lookupReview(choice, review);
    CoreCurrentUserProfile profile = profile(actor, unit, "ACTIVE", "ACADEMIC_UNIT_STAFF");
    profile =
        switch (invalidScope) {
          case "nullProfile" -> null;
          case "nullUser" -> new CoreCurrentUserProfile(null, profile.roleAssignments());
          case "inactive" -> profile(actor, unit, "DISABLED", "ACADEMIC_UNIT_STAFF");
          case "nullRoles" -> new CoreCurrentUserProfile(profile.user(), null);
          case "wrongRole" -> profile(actor, unit, "ACTIVE", "ADMISSIONS_MANAGER");
          default -> profile(actor, UUID.randomUUID(), "ACTIVE", "ACADEMIC_UNIT_STAFF");
        };
    CoreCurrentUserProfile suppliedProfile = profile;
    assertThatThrownBy(
            () ->
                service.recommend(
                    application.getId(),
                    choice.getId(),
                    "RECOMMEND_ADMIT",
                    REASON,
                    suppliedProfile))
        .isInstanceOf(AccessDeniedException.class);
    assertThat(review.getStatus()).isEqualTo(AcademicReviewStatus.OPEN);
    verifyNoInteractions(recommendations);
  }

  @ParameterizedTest
  @ValueSource(strings = {"OPEN", "RETURNED", "CLAIMED"})
  void recommendationClaimsOpenOrReturnedReviewAndSequencesAdvisoryEvidence(String status) {
    ApplicationProgrammeChoice choice = choice(EvaluationStatus.ELIGIBLE);
    underReview();
    application.applyEvaluationOutcome(true, true, REASON);
    application.enterAcademicReview(REASON);
    choice.enterAcademicReview();
    AcademicReview review = review(choice);
    if (!status.equals("OPEN")) review.claim(actor, NOW, 0);
    if (status.equals("RETURNED")) {
      review.markRecommended(actor, 0);
      review.returnForReconsideration();
    }
    lookupReview(choice, review);
    when(recommendations.countByAcademicReviewIdAndDeletedAtIsNull(review.getId())).thenReturn(2);
    service.recommend(
        application.getId(),
        choice.getId(),
        " recommend_admit ",
        " " + REASON + " ",
        profile(actor, unit, "ACTIVE", "ACADEMIC_UNIT_STAFF"));
    assertThat(review.getStatus()).isEqualTo(AcademicReviewStatus.RECOMMENDED);
    ArgumentCaptor<AcademicRecommendation> capture =
        ArgumentCaptor.forClass(AcademicRecommendation.class);
    verify(recommendations).save(capture.capture());
    assertThat(capture.getValue().getRecommendationSequence()).isEqualTo(3);
    assertThat(capture.getValue().getReason()).isEqualTo(REASON);
    assertThat(capture.getValue().getReviewStatus())
        .isEqualTo(AcademicRecommendationReviewStatus.PENDING);
    verifyNoInteractions(decisions, offers);
  }

  @ParameterizedTest
  @ValueSource(strings = {"RECOMMENDED", "COMPLETED", "CANCELLED", "CLAIMED_BY_OTHER"})
  void closedOrOtherClaimedReviewRejectsFurtherRecommendationsBeforeWritingEvidence(String status) {
    ApplicationProgrammeChoice choice = choice(EvaluationStatus.ELIGIBLE);
    underReview();
    application.applyEvaluationOutcome(true, true, REASON);
    application.enterAcademicReview(REASON);
    choice.enterAcademicReview();
    AcademicReview review = review(choice);
    review.claim(status.equals("CLAIMED_BY_OTHER") ? UUID.randomUUID() : actor, NOW, 0);
    if (status.equals("RECOMMENDED") || status.equals("COMPLETED"))
      review.markRecommended(actor, 0);
    if (status.equals("COMPLETED")) review.complete(NOW);
    if (status.equals("CANCELLED")) review.cancel(NOW);
    lookupReview(choice, review);
    assertThatThrownBy(
            () ->
                service.recommend(
                    application.getId(),
                    choice.getId(),
                    "RECOMMEND_REJECT",
                    REASON,
                    profile(actor, unit, "ACTIVE", "ACADEMIC_UNIT_STAFF")))
        .isInstanceOf(IllegalStateException.class);
    verifyNoInteractions(recommendations, decisions, offers);
    verify(reviews, never()).saveAndFlush(any());
  }

  @Test
  void staleReviewCannotRecommendForAnInactiveApplicationOrChoice() {
    ApplicationProgrammeChoice choice = choice(EvaluationStatus.ELIGIBLE);
    AcademicReview review = review(choice);
    lookupReview(choice, review);
    var profile = profile(actor, unit, "ACTIVE", "ACADEMIC_UNIT_STAFF");
    assertThatThrownBy(
            () ->
                service.recommend(
                    application.getId(), choice.getId(), "RECOMMEND_ADMIT", REASON, profile))
        .isInstanceOf(IllegalStateException.class);
    underReview();
    application.applyEvaluationOutcome(true, true, REASON);
    application.enterAcademicReview(REASON);
    assertThatThrownBy(
            () ->
                service.recommend(
                    application.getId(), choice.getId(), "RECOMMEND_ADMIT", REASON, profile))
        .isInstanceOf(IllegalStateException.class);
    verifyNoInteractions(recommendations);
  }

  @Test
  void returningRecommendationPreservesHistoryAndReopensReview() {
    ApplicationProgrammeChoice choice = choice(EvaluationStatus.ELIGIBLE);
    AcademicReview review = recommendedReview(choice);
    AcademicRecommendation recommendation =
        pendingRecommendation(review, RecommendationOutcome.RECOMMEND_ADMIT);
    service.returnRecommendation(
        application.getId(), choice.getId(), " " + REASON + " ", decisionMaker());
    assertThat(review.getStatus()).isEqualTo(AcademicReviewStatus.RETURNED);
    assertThat(review.getClaimedByUserId()).isNull();
    assertThat(recommendation.getReviewStatus())
        .isEqualTo(AcademicRecommendationReviewStatus.RETURNED);
    assertThat(recommendation.getReviewReason()).isEqualTo(REASON);
  }

  @ParameterizedTest
  @CsvSource({
    "RECOMMEND_ADMIT,ADMIT,APPROVED",
    "RECOMMEND_REJECT,ADMIT,OVERRIDDEN",
    "RECOMMEND_REJECT,REJECT,APPROVED",
    "RECOMMEND_ADMIT,REJECT,OVERRIDDEN"
  })
  void decisionAuditsRecommendationAgreementAndProducesOnlyAdmittedOffers(
      RecommendationOutcome recommended,
      DecisionOutcome decision,
      AcademicRecommendationReviewStatus reviewStatus) {
    underReview();
    application.applyEvaluationOutcome(true, true, REASON);
    application.enterAcademicReview(REASON);
    ApplicationProgrammeChoice first = choice(EvaluationStatus.ELIGIBLE);
    first.enterAcademicReview();
    var lower = decision == DecisionOutcome.ADMIT ? choice(null) : null;
    AcademicReview review = recommendedReview(first);
    AcademicRecommendation recommendation = pendingRecommendation(review, recommended);
    if (decision == DecisionOutcome.ADMIT)
      when(identifiers.nextOfferNumber(application.getIntakeCode())).thenReturn("OFFER-2026-1");
    AdmissionOfferSummary summary =
        service.decide(
            application.getId(), first.getId(), decision.name(), REASON, decisionMaker());
    assertThat(recommendation.getReviewStatus()).isEqualTo(reviewStatus);
    assertThat(review.getStatus()).isEqualTo(AcademicReviewStatus.COMPLETED);
    assertThat(application.getStatus())
        .isEqualTo(
            decision == DecisionOutcome.ADMIT
                ? ApplicationStatus.ADMITTED
                : ApplicationStatus.REJECTED);
    if (decision == DecisionOutcome.ADMIT) {
      assertThat(summary.status()).isEqualTo("DRAFT");
      assertThat(summary.offerBatchId()).isNull();
      assertThat(summary.offerNumber()).isEqualTo("OFFER-2026-1");
      assertThat(lower.getChoiceStatus()).isEqualTo(ProgrammeChoiceStatus.REJECTED);
      verify(offerEvents).save(any());
    } else {
      assertThat(summary).isNull();
      verifyNoInteractions(offers, offerEvents);
    }
  }

  @Test
  void rejectionOpensNextConditionalChoiceWithoutRejectingTheApplication() {
    underReview();
    application.applyEvaluationOutcome(true, true, REASON);
    application.enterAcademicReview(REASON);
    ApplicationProgrammeChoice first = choice(EvaluationStatus.ELIGIBLE);
    first.enterAcademicReview();
    ApplicationProgrammeChoice second = choice(EvaluationStatus.CONDITIONALLY_ELIGIBLE);
    pendingRecommendation(recommendedReview(first), RecommendationOutcome.RECOMMEND_REJECT);
    hierarchy(second);
    assertThat(
            service.decide(application.getId(), first.getId(), "REJECT", REASON, decisionMaker()))
        .isNull();
    assertThat(second.getChoiceStatus()).isEqualTo(ProgrammeChoiceStatus.UNDER_ACADEMIC_REVIEW);
    assertThat(application.getStatus()).isEqualTo(ApplicationStatus.UNDER_ACADEMIC_REVIEW);
    verify(choices).saveAndFlush(second);
  }

  @ParameterizedTest
  @ValueSource(booleans = {true, false})
  void repeatedDecisionReturnsExistingOutcomeWithoutDuplicatingEvidence(boolean hasOffer) {
    ApplicationProgrammeChoice choice = choice(EvaluationStatus.ELIGIBLE);
    when(decisions.existsByProgrammeChoiceIdAndDeletedAtIsNull(choice.getId())).thenReturn(true);
    lookupReview(choice, review(choice));
    if (hasOffer) {
      ProgrammeChoiceDecision decision =
          new ProgrammeChoiceDecision(
              application, choice, DecisionOutcome.ADMIT, REASON, null, actor, NOW);
      AdmissionOffer existing =
          identified(new AdmissionOffer(application, choice, decision, "OFFER-EXISTING"));
      when(offers.findByProgrammeChoiceIdAndDeletedAtIsNull(choice.getId()))
          .thenReturn(Optional.of(existing));
    }
    AdmissionOfferSummary summary =
        service.decide(application.getId(), choice.getId(), "ADMIT", REASON, decisionMaker());
    if (hasOffer) assertThat(summary.offerNumber()).isEqualTo("OFFER-EXISTING");
    else assertThat(summary).isNull();
    verifyNoInteractions(recommendations, offerEvents, applicationEvents);
    verify(decisions, never()).saveAndFlush(any());
  }

  @Test
  void commandsRejectMissingApplicationChoiceOrCrossApplicationChoice() {
    assertThatThrownBy(() -> service.advance(UUID.randomUUID(), actor))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("Application not found.");
    assertThatThrownBy(
            () ->
                service.decide(
                    application.getId(), UUID.randomUUID(), "ELIGIBLE", REASON, decisionMaker()))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("Programme choice not found.");
    Application other = newApplication(false);
    ApplicationProgrammeChoice foreign =
        identified(new ApplicationProgrammeChoice(other, snapshot(), 1));
    when(choices.findById(foreign.getId())).thenReturn(Optional.of(foreign));
    assertThatThrownBy(
            () ->
                service.decide(
                    application.getId(), foreign.getId(), "ELIGIBLE", REASON, decisionMaker()))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("does not belong");
  }

  @ParameterizedTest
  @ValueSource(strings = {"recommend", "return", "decide"})
  void commandsRequireExistingAcademicReview(String command) {
    ApplicationProgrammeChoice choice = choice(EvaluationStatus.ELIGIBLE);
    assertThatThrownBy(
            () -> {
              switch (command) {
                case "recommend" ->
                    service.recommend(
                        application.getId(),
                        choice.getId(),
                        "RECOMMEND_ADMIT",
                        REASON,
                        profile(actor, unit, "ACTIVE", "ACADEMIC_UNIT_STAFF"));
                case "return" ->
                    service.returnRecommendation(
                        application.getId(), choice.getId(), REASON, decisionMaker());
                default ->
                    service.decide(
                        application.getId(), choice.getId(), "ADMIT", REASON, decisionMaker());
              }
            })
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("Academic review");
  }

  @ParameterizedTest
  @ValueSource(strings = {"return", "decide"})
  void admissionActionsRequirePendingRecommendation(String command) {
    ApplicationProgrammeChoice choice = choice(EvaluationStatus.ELIGIBLE);
    lookupReview(choice, review(choice));
    assertThatThrownBy(
            () -> {
              if (command.equals("return"))
                service.returnRecommendation(
                    application.getId(), choice.getId(), REASON, decisionMaker());
              else
                service.decide(
                    application.getId(), choice.getId(), "ADMIT", REASON, decisionMaker());
            })
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("recommendation");
  }

  private Application newApplication(boolean feeRequired) {
    return identified(
        new Application(
            UUID.randomUUID(),
            "AUG26",
            "August intake",
            LocalDate.of(2026, 1, 1),
            LocalDate.of(2026, 12, 31),
            3,
            identified(
                new Applicant(
                    UUID.randomUUID(),
                    "A000001",
                    "LOCAL",
                    "Tariro",
                    "Moyo",
                    "applicant@example.test")),
            type,
            "APP-1",
            feeRequired));
  }

  @Test
  void missingPreferenceCannotOpenAnAcademicReview() {
    underReview();
    assertThatThrownBy(() -> service.advance(application.getId(), actor))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("No programme is available");
    verifyNoInteractions(academic);
  }

  @Test
  void aLowerPreferenceIsRecommendedAndDecidedWhileTheFirstIsStillOpen() {
    var first = choice(null);
    var second = choice(null);
    underReview();
    application.applyEvaluationOutcome(true, true, REASON);
    application.enterAcademicReview(REASON);
    first.enterAcademicReview();
    second.enterAcademicReview();
    var review = review(second);
    lookupReview(second, review);
    var staff = profile(actor, unit, "ACTIVE", "ACADEMIC_UNIT_STAFF");
    service.recommend(application.getId(), second.getId(), "RECOMMEND_ADMIT", REASON, staff);
    assertThat(review.getStatus()).isEqualTo(AcademicReviewStatus.RECOMMENDED);
    pendingRecommendation(review, RecommendationOutcome.RECOMMEND_ADMIT);
    AcademicReview firstReview = review(first);
    lookupReview(first, firstReview);
    when(identifiers.nextOfferNumber(any(String.class))).thenReturn("OFFER-2");

    assertThat(
            service.decide(application.getId(), second.getId(), "ADMIT", REASON, decisionMaker()))
        .isNotNull();

    assertThat(second.getChoiceStatus()).isEqualTo(ProgrammeChoiceStatus.ADMITTED);
    assertThat(first.getChoiceStatus()).isEqualTo(ProgrammeChoiceStatus.REJECTED);
    assertThat(first.getDecisionReason()).isEqualTo("Closed because BSC was admitted.");
    assertThat(firstReview.getStatus()).isEqualTo(AcademicReviewStatus.CANCELLED);
  }

  @Test
  void rejectionKeepsTheApplicationInSelectionWhileAnotherProgrammeIsOpen() {
    underReview();
    application.applyEvaluationOutcome(true, true, REASON);
    application.enterAcademicReview(REASON);
    ApplicationProgrammeChoice first = choice(EvaluationStatus.ELIGIBLE);
    first.enterAcademicReview();
    ApplicationProgrammeChoice second = choice(EvaluationStatus.ELIGIBLE);
    second.enterAcademicReview();
    ApplicationProgrammeChoice third = choice(EvaluationStatus.ELIGIBLE);
    third.enterAcademicReview();
    pendingRecommendation(recommendedReview(first), RecommendationOutcome.RECOMMEND_REJECT);

    service.decide(application.getId(), first.getId(), "REJECT", REASON, decisionMaker());

    assertThat(application.getStatus()).isEqualTo(ApplicationStatus.UNDER_ACADEMIC_REVIEW);
    assertThat(application.getStatusReason())
        .isEqualTo("2 programmes remain in faculty selection.");
    verifyNoInteractions(academic);
  }

  @Test
  void reversalReopensARejectedProgrammeWithAFreshReviewAndAuditsIt() {
    underReview();
    application.applyEvaluationOutcome(true, true, REASON);
    application.enterAcademicReview(REASON);
    ApplicationProgrammeChoice only = choice(EvaluationStatus.ELIGIBLE);
    only.enterAcademicReview();
    AcademicReview old = recommendedReview(only);
    pendingRecommendation(old, RecommendationOutcome.RECOMMEND_REJECT);
    service.decide(application.getId(), only.getId(), "REJECT", REASON, decisionMaker());
    assertThat(application.getStatus()).isEqualTo(ApplicationStatus.REJECTED);
    ArgumentCaptor<ProgrammeChoiceDecision> saved =
        ArgumentCaptor.forClass(ProgrammeChoiceDecision.class);
    verify(decisions).saveAndFlush(saved.capture());
    when(decisions.findAllByApplicationIdAndDeletedAtIsNullOrderByDecidedAtDesc(
            application.getId()))
        .thenReturn(List.of(saved.getValue()));
    when(reviews.findByApplicationIdAndProgrammeChoiceIdAndDeletedAtIsNull(
            application.getId(), only.getId()))
        .thenReturn(Optional.of(old), Optional.empty());
    hierarchy(only);

    service.reverseRejection(
        application.getId(), only.getId(), "  Appeal upheld by Senate.  ", actor);

    assertThat(only.getChoiceStatus()).isEqualTo(ProgrammeChoiceStatus.UNDER_ACADEMIC_REVIEW);
    assertThat(application.getStatus()).isEqualTo(ApplicationStatus.UNDER_ACADEMIC_REVIEW);
    assertThat(application.getStatusReason())
        .isEqualTo("Rejection of BSC reversed: Appeal upheld by Senate.");
    assertThat(saved.getValue().isDeleted()).isTrue();
    assertThat(old.isDeleted()).isTrue();
    ArgumentCaptor<ProgrammeReassignmentEvent> event =
        ArgumentCaptor.forClass(ProgrammeReassignmentEvent.class);
    verify(routingEvents).save(event.capture());
    assertThat(event.getValue().getOutcome())
        .isEqualTo(ProgrammeReassignmentOutcome.REJECTION_REVERSED);
    assertThat(event.getValue().getEvidenceJson())
        .contains("\"reason\":\"Appeal upheld by Senate.\"")
        .contains("\"applicationStatusBefore\":\"REJECTED\"")
        .contains(saved.getValue().getId().toString());
  }

  @Test
  void reversalWithoutAnActiveDecisionOrReviewStillReopensTheProgramme() {
    underReview();
    application.applyEvaluationOutcome(true, true, REASON);
    application.enterAcademicReview(REASON);
    ApplicationProgrammeChoice open = choice(EvaluationStatus.ELIGIBLE);
    open.enterAcademicReview();
    ApplicationProgrammeChoice closed = choice(EvaluationStatus.ELIGIBLE);
    closed.closeAfterHigherRankAdmission("Closed");
    AcademicReview openReview = review(closed);
    lookupReview(closed, openReview);
    hierarchy(closed);
    when(reviews.findByApplicationIdAndProgrammeChoiceIdAndDeletedAtIsNull(
            application.getId(), closed.getId()))
        .thenReturn(Optional.of(openReview), Optional.empty());

    service.reverseRejection(application.getId(), closed.getId(), "Capacity was released.", actor);

    assertThat(openReview.getStatus()).isEqualTo(AcademicReviewStatus.CANCELLED);
    assertThat(closed.getChoiceStatus()).isEqualTo(ProgrammeChoiceStatus.UNDER_ACADEMIC_REVIEW);
    verify(routingEvents).save(any());
  }

  @Test
  void reversalIsRefusedForOpenProgrammesOffersAndApplicationsOutsideSelection() {
    underReview();
    ApplicationProgrammeChoice open = choice(EvaluationStatus.ELIGIBLE);
    ApplicationProgrammeChoice rejected = choice(EvaluationStatus.ELIGIBLE);
    rejected.closeAfterHigherRankAdmission("Closed");
    assertThatThrownBy(
            () ->
                service.reverseRejection(application.getId(), open.getId(), "Reopen it now", actor))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("Only a rejected programme");
    assertThatThrownBy(
            () ->
                service.reverseRejection(
                    application.getId(), rejected.getId(), "Reopen it now", actor))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("during faculty selection");
    assertThatThrownBy(
            () -> service.reverseRejection(application.getId(), rejected.getId(), " ", actor))
        .isInstanceOf(IllegalArgumentException.class);
    when(offers.findAllByApplicationIdAndDeletedAtIsNullOrderByCreatedAtDesc(application.getId()))
        .thenReturn(List.of(org.mockito.Mockito.mock(AdmissionOffer.class)));
    assertThatThrownBy(
            () ->
                service.reverseRejection(
                    application.getId(), rejected.getId(), "Reopen it now", actor))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("offer exists");
    verifyNoInteractions(routingEvents);
  }

  private void underReview() {
    application.submit(REASON);
    application.moveToUnderReview(actor, REASON);
  }

  private ApplicationProgrammeChoice choice(EvaluationStatus status) {
    ApplicationProgrammeChoice choice =
        identified(
            new ApplicationProgrammeChoice(application, snapshot(), programmeChoices.size() + 1));
    if (status != null) choice.recordEvaluation(status, REASON);
    programmeChoices.add(choice);
    lenient().when(choices.findById(choice.getId())).thenReturn(Optional.of(choice));
    return choice;
  }

  private ProgrammeSelectionSnapshot snapshot() {
    return new ProgrammeSelectionSnapshot(
        UUID.randomUUID(),
        UUID.randomUUID(),
        "BSC",
        "Science",
        "BSc",
        UUID.randomUUID(),
        "Computing",
        "2026");
  }

  private AcademicReview review(ApplicationProgrammeChoice choice) {
    return identified(
        new AcademicReview(
            application,
            choice,
            choice.getOwningAcademicUnitId(),
            "CS",
            "Computing",
            unit,
            "SCI",
            "Science",
            "[]"));
  }

  private void lookupReview(ApplicationProgrammeChoice choice, AcademicReview review) {
    when(reviews.findByApplicationIdAndProgrammeChoiceIdAndDeletedAtIsNull(
            application.getId(), choice.getId()))
        .thenReturn(Optional.of(review));
  }

  private AcademicReview recommendedReview(ApplicationProgrammeChoice choice) {
    AcademicReview review = review(choice);
    review.claim(actor, NOW, 0);
    review.markRecommended(actor, 0);
    lookupReview(choice, review);
    return review;
  }

  private AcademicRecommendation pendingRecommendation(
      AcademicReview review, RecommendationOutcome outcome) {
    AcademicRecommendation recommendation =
        identified(new AcademicRecommendation(review, 1, outcome, REASON, actor, NOW));
    when(recommendations.findByAcademicReviewIdAndReviewStatusAndDeletedAtIsNull(
            review.getId(), AcademicRecommendationReviewStatus.PENDING))
        .thenReturn(Optional.of(recommendation));
    return recommendation;
  }

  private void hierarchy(ApplicationProgrammeChoice choice) {
    AcademicUnitHierarchyNode highest =
        new AcademicUnitHierarchyNode(
            unit, UUID.randomUUID(), "FACULTY", null, "SCI", "Science", "ACTIVE", null, null, 0);
    AcademicUnitHierarchyNode owning =
        new AcademicUnitHierarchyNode(
            choice.getOwningAcademicUnitId(),
            UUID.randomUUID(),
            "DEPARTMENT",
            unit,
            "CS",
            "Computing",
            "ACTIVE",
            null,
            null,
            0);
    when(academic.getProgrammeHierarchy(choice.getProgrammeId()))
        .thenReturn(
            new ProgrammeHierarchyResolution(
                choice.getProgrammeId(),
                "BSC",
                "Science",
                owning,
                highest,
                List.of(owning, highest)));
  }

  private void readyEvidence() {
    lenient()
        .when(duplicates.check(application))
        .thenReturn(
            new ApplicationDuplicateCheckService.DuplicateCheckResult(
                true, "Identity checks passed."));
    lenient().when(documents.isReadyForReview(application)).thenReturn(true);
    lenient()
        .when(
            sections.findAllByApplicationIdAndDeletedAtIsNullOrderBySortOrderAsc(
                application.getId()))
        .thenReturn(List.of(section(true, true)));
    ApplicantQualificationSitting sitting =
        new ApplicantQualificationSitting(
            application, QualificationLevel.A_LEVEL, null, "01", "02", 2025);
    sitting.verify(actor, NOW);
    lenient()
        .when(
            qualifications.findAllByApplicationIdAndDeletedAtIsNullOrderByYearWrittenDesc(
                application.getId()))
        .thenReturn(List.of(sitting));
  }

  private ApplicationSection section(boolean required, boolean complete) {
    ApplicationSection section =
        new ApplicationSection(
            application,
            new ApplicationTypeSection(
                type, "PERSONAL", "Personal details", required, false, 1, 1));
    if (complete) section.recordStatus(ApplicationSectionStatus.COMPLETE, REASON, NOW);
    return section;
  }

  private CoreCurrentUserProfile decisionMaker() {
    return new CoreCurrentUserProfile(
        profile(actor, unit, "ACTIVE", "ADMISSIONS_OFFICER").user(),
        List.of(),
        List.of(),
        List.of("ADMISSIONS_DECISION_MAKE"),
        true);
  }

  private CoreCurrentUserProfile profile(
      UUID userId, UUID academicUnit, String status, String role) {
    return new CoreCurrentUserProfile(
        new CoreUserSummary(
            userId, UUID.randomUUID(), "staff", "staff@example.test", "Academic Staff", status),
        List.of(
            new CoreRoleAssignmentSummary(
                UUID.randomUUID(), UUID.randomUUID(), role, "Academic Staff", academicUnit)));
  }

  private <T> T identified(T entity) {
    ReflectionTestUtils.setField(entity, "id", UUID.randomUUID());
    return entity;
  }
}
