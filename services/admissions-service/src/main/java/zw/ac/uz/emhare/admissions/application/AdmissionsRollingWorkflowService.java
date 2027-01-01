package zw.ac.uz.emhare.admissions.application;

import jakarta.transaction.Transactional;
import java.time.Clock;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;
import zw.ac.uz.emhare.admissions.domain.model.AcademicRecommendation;
import zw.ac.uz.emhare.admissions.domain.model.AcademicRecommendationReviewStatus;
import zw.ac.uz.emhare.admissions.domain.model.AcademicReview;
import zw.ac.uz.emhare.admissions.domain.model.AcademicReviewStatus;
import zw.ac.uz.emhare.admissions.domain.model.AdmissionOffer;
import zw.ac.uz.emhare.admissions.domain.model.Application;
import zw.ac.uz.emhare.admissions.domain.model.ApplicationClearance;
import zw.ac.uz.emhare.admissions.domain.model.ApplicationClearanceOutcome;
import zw.ac.uz.emhare.admissions.domain.model.ApplicationProgrammeChoice;
import zw.ac.uz.emhare.admissions.domain.model.ApplicationSection;
import zw.ac.uz.emhare.admissions.domain.model.ApplicationStatus;
import zw.ac.uz.emhare.admissions.domain.model.ApplicationStatusEvent;
import zw.ac.uz.emhare.admissions.domain.model.DecisionOutcome;
import zw.ac.uz.emhare.admissions.domain.model.OfferStatus;
import zw.ac.uz.emhare.admissions.domain.model.OfferStatusEvent;
import zw.ac.uz.emhare.admissions.domain.model.ProgrammeChoiceDecision;
import zw.ac.uz.emhare.admissions.domain.model.ProgrammeChoiceSource;
import zw.ac.uz.emhare.admissions.domain.model.ProgrammeChoiceStatus;
import zw.ac.uz.emhare.admissions.domain.model.QualificationResultStatus;
import zw.ac.uz.emhare.admissions.domain.model.RecommendationOutcome;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.AcademicRecommendationRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.AcademicReviewRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.AdmissionOfferRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ApplicantQualificationSittingRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ApplicationClearanceRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ApplicationProgrammeChoiceRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ApplicationRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ApplicationSectionRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ApplicationStatusEventRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.OfferStatusEventRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ProgrammeChoiceDecisionRepository;
import zw.ac.uz.emhare.admissions.integration.AcademicSetupCatalogueClient;
import zw.ac.uz.emhare.admissions.integration.AdmissionsIntegrationOutboxService;
import zw.ac.uz.emhare.admissions.integration.CoreIdentityClient.CoreCurrentUserProfile;

/** Idempotent applicant-level admissions orchestration required by ADR-0014. @author Tinashe K */
@Service
public class AdmissionsRollingWorkflowService {
  private final ApplicationRepository applicationRepository;
  private final ApplicationProgrammeChoiceRepository choiceRepository;
  private final AcademicReviewRepository reviewRepository;
  private final AcademicRecommendationRepository recommendationRepository;
  private final ProgrammeChoiceDecisionRepository decisionRepository;
  private final AdmissionOfferRepository offerRepository;
  private final ApplicationStatusEventRepository applicationStatusEventRepository;
  private final OfferStatusEventRepository offerStatusEventRepository;
  private final AcademicSetupCatalogueClient academicSetupCatalogueClient;
  private final AdmissionsIdentifierGenerator identifierGenerator;
  private final ObjectMapper objectMapper;
  private final Clock clock;
  private final AdmissionsDocumentService documentService;
  private final ApplicationSectionRepository sectionRepository;
  private final ApplicantQualificationSittingRepository qualificationRepository;
  private final ApplicationClearanceRepository clearanceRepository;
  private final AdmissionsIntegrationOutboxService outboxService;
  private final ApplicationDuplicateCheckService duplicateCheckService;

  public AdmissionsRollingWorkflowService(
      ApplicationRepository applicationRepository,
      ApplicationProgrammeChoiceRepository choiceRepository,
      AcademicReviewRepository reviewRepository,
      AcademicRecommendationRepository recommendationRepository,
      ProgrammeChoiceDecisionRepository decisionRepository,
      AdmissionOfferRepository offerRepository,
      ApplicationStatusEventRepository applicationStatusEventRepository,
      OfferStatusEventRepository offerStatusEventRepository,
      AcademicSetupCatalogueClient academicSetupCatalogueClient,
      AdmissionsIdentifierGenerator identifierGenerator,
      ObjectMapper objectMapper,
      Clock clock,
      AdmissionsDocumentService documentService,
      ApplicationSectionRepository sectionRepository,
      ApplicantQualificationSittingRepository qualificationRepository,
      ApplicationClearanceRepository clearanceRepository,
      AdmissionsIntegrationOutboxService outboxService,
      ApplicationDuplicateCheckService duplicateCheckService) {
    this.applicationRepository = applicationRepository;
    this.choiceRepository = choiceRepository;
    this.reviewRepository = reviewRepository;
    this.recommendationRepository = recommendationRepository;
    this.decisionRepository = decisionRepository;
    this.offerRepository = offerRepository;
    this.applicationStatusEventRepository = applicationStatusEventRepository;
    this.offerStatusEventRepository = offerStatusEventRepository;
    this.academicSetupCatalogueClient = academicSetupCatalogueClient;
    this.identifierGenerator = identifierGenerator;
    this.objectMapper = objectMapper;
    this.clock = clock;
    this.documentService = documentService;
    this.sectionRepository = sectionRepository;
    this.qualificationRepository = qualificationRepository;
    this.clearanceRepository = clearanceRepository;
    this.outboxService = outboxService;
    this.duplicateCheckService = duplicateCheckService;
  }

  @Transactional
  public void advance(UUID applicationId, UUID actorUserId) {
    Application application = application(applicationId);
    if (application.getStatus() == ApplicationStatus.SUBMITTED) {
      ApplicationDuplicateCheckService.DuplicateCheckResult duplicateCheck =
          duplicateCheckService.check(application);
      if (readyForRollingProcessing(application, duplicateCheck)) {
        ApplicationStatus previous = application.getStatus();
        application.moveToUnderReview(
            actorUserId, "Application entered rolling admissions processing.");
        if (clearanceRepository
            .findByApplicationIdAndOutcomeAndDeletedAtIsNull(
                applicationId, ApplicationClearanceOutcome.CONFIRMED)
            .isEmpty()) {
          clearanceRepository.save(
              new ApplicationClearance(
                  application,
                  actorUserId,
                  "Submission, payment, sections, qualifications, documents and duplicate checks"
                      + " cleared.",
                  duplicateCheck.summary(),
                  clock.instant()));
        }
        recordStatus(application, previous, actorUserId);
        outboxService.enqueueVerificationDecisionNotification(application);
      }
    }
    if (application.permitsEligibilityEvaluation() && application.canEnterReview()) {
      openFirstPreference(application, actorUserId);
    }
  }

  private boolean readyForRollingProcessing(
      Application application,
      ApplicationDuplicateCheckService.DuplicateCheckResult duplicateCheck) {
    if (!duplicateCheck.passed()) return false;
    if (!application.canEnterReview()) return false;
    if (!documentService.isReadyForReview(application)) return false;
    List<ApplicationSection> requiredSections =
        sectionRepository
            .findAllByApplicationIdAndDeletedAtIsNullOrderBySortOrderAsc(application.getId())
            .stream()
            .filter(ApplicationSection::isRequired)
            .toList();
    if (requiredSections.stream().anyMatch(section -> !section.isComplete())) return false;
    var qualifications =
        qualificationRepository.findAllByApplicationIdAndDeletedAtIsNullOrderByYearWrittenDesc(
            application.getId());
    return !qualifications.isEmpty()
        && qualifications.stream()
            .allMatch(
                sitting -> sitting.getVerificationStatus() == QualificationResultStatus.VERIFIED);
  }

  @Transactional
  public void recommend(
      UUID applicationId,
      UUID choiceId,
      String recommendationCode,
      String reason,
      CoreCurrentUserProfile profile) {
    Application application = application(applicationId);
    ApplicationProgrammeChoice choice = choice(application, choiceId);
    AcademicReview review =
        reviewRepository
            .findByApplicationIdAndProgrammeChoiceIdAndDeletedAtIsNull(applicationId, choiceId)
            .orElseThrow(
                () ->
                    new IllegalStateException(
                        "Academic review is not open for this programme choice."));
    requireAcademicUnitScope(profile, review);
    UUID actorUserId = profile.user().id();
    if (!review.canRecordRecommendation(actorUserId)
        || !FacultySelection.priorRejections(review, decisionRepository)) {
      throw new IllegalStateException(
          "This academic review is no longer available for your recommendation.");
    }
    if (review.getStatus() == AcademicReviewStatus.OPEN
        || review.getStatus() == AcademicReviewStatus.RETURNED) {
      review.claim(actorUserId, clock.instant(), review.getVersion());
    }
    RecommendationOutcome recommendation =
        parseEnum(RecommendationOutcome.class, recommendationCode, "academic recommendation");
    int sequence =
        recommendationRepository.countByAcademicReviewIdAndDeletedAtIsNull(review.getId()) + 1;
    recommendationRepository.save(
        new AcademicRecommendation(
            review, sequence, recommendation, required(reason), actorUserId, clock.instant()));
    review.markRecommended(actorUserId, review.getVersion());
    reviewRepository.saveAndFlush(review);
  }

  @Transactional
  public void returnRecommendation(
      UUID applicationId, UUID choiceId, String reason, UUID actorUserId) {
    Application application = application(applicationId);
    choice(application, choiceId);
    AcademicReview review =
        reviewRepository
            .findByApplicationIdAndProgrammeChoiceIdAndDeletedAtIsNull(applicationId, choiceId)
            .orElseThrow(() -> new IllegalStateException("Academic review was not found."));
    AcademicRecommendation recommendation =
        recommendationRepository
            .findByAcademicReviewIdAndReviewStatusAndDeletedAtIsNull(
                review.getId(), AcademicRecommendationReviewStatus.PENDING)
            .orElseThrow(
                () ->
                    new IllegalStateException("A pending academic recommendation was not found."));
    String returnReason = required(reason);
    recommendation.returnForReconsideration(actorUserId, returnReason, clock.instant());
    review.returnForReconsideration();
    recommendationRepository.save(recommendation);
    reviewRepository.saveAndFlush(review);
  }

  @Transactional
  public AdmissionOfferSummary decide(
      UUID applicationId, UUID choiceId, String decisionCode, String reason, UUID actorUserId) {
    Application application = application(applicationId);
    ApplicationProgrammeChoice choice = choice(application, choiceId);
    if (decisionRepository.existsByProgrammeChoiceIdAndDeletedAtIsNull(choiceId)) {
      return offerRepository
          .findByProgrammeChoiceIdAndDeletedAtIsNull(choiceId)
          .map(offer -> AdmissionOfferSummary.from(offer, List.of(), null))
          .orElse(null);
    }
    AcademicReview review =
        reviewRepository
            .findByApplicationIdAndProgrammeChoiceIdAndDeletedAtIsNull(applicationId, choiceId)
            .orElseThrow(() -> new IllegalStateException("Academic review was not found."));
    AcademicRecommendation recommendation =
        recommendationRepository
            .findByAcademicReviewIdAndReviewStatusAndDeletedAtIsNull(
                review.getId(), AcademicRecommendationReviewStatus.PENDING)
            .orElseThrow(
                () ->
                    new IllegalStateException(
                        "An academic recommendation is required before the final decision."));
    if (!FacultySelection.priorRejections(review, decisionRepository))
      throw new IllegalStateException("A higher preference is still undecided.");
    DecisionOutcome decision = parseEnum(DecisionOutcome.class, decisionCode, "admission decision");
    if (matches(recommendation.getRecommendation(), decision)) {
      recommendation.approve(actorUserId, reason, clock.instant());
    } else {
      recommendation.override(actorUserId, reason, clock.instant());
    }
    ProgrammeChoiceDecision savedDecision =
        decisionRepository.saveAndFlush(
            new ProgrammeChoiceDecision(
                application,
                choice,
                decision,
                required(reason),
                recommendation,
                actorUserId,
                clock.instant()));
    choice.recordDecision(decision, reason);
    review.complete(clock.instant());
    reviewRepository.save(review);
    choiceRepository.saveAndFlush(choice);

    ApplicationStatus previousApplicationStatus = application.getStatus();
    if (decision == DecisionOutcome.ADMIT) {
      application.recordChoiceDecision(decision, reason);
      closeLowerChoices(application, choice);
      AdmissionOffer offer =
          offerRepository.saveAndFlush(
              new AdmissionOffer(
                  application,
                  choice,
                  savedDecision,
                  identifierGenerator.nextOfferNumber(application.getIntakeCode())));
      offerStatusEventRepository.save(
          new OfferStatusEvent(
              offer,
              null,
              OfferStatus.DRAFT,
              "Draft offer created from direct admission decision.",
              actorUserId,
              clock.instant()));
      recordStatus(application, previousApplicationStatus, actorUserId);
      return AdmissionOfferSummary.from(offer, List.of(), null);
    }

    ApplicationProgrammeChoice next = nextPreference(application);
    if (next != null) {
      application.continueAfterChoiceRejection(
          "Continuing with choice " + next.getChoiceRank() + ".");
      startReview(next);
    } else {
      application.rejectAfterAllChoices("All applicant programme choices were rejected.");
    }
    recordStatus(application, previousApplicationStatus, actorUserId);
    return null;
  }

  private void openFirstPreference(Application application, UUID actorUserId) {
    if (reviewRepository
        .findAllByApplicationIdAndDeletedAtIsNullOrderByCreatedAtDesc(application.getId())
        .stream()
        .anyMatch(
            review ->
                review.getStatus() != AcademicReviewStatus.COMPLETED
                    && review.getStatus() != AcademicReviewStatus.CANCELLED)) return;
    var next = nextPreference(application);
    if (next == null)
      throw new IllegalStateException("No applicant choice is available for review.");
    startReview(next);
    var previous = application.getStatus();
    application.enterAcademicReview(
        "Academic review opened for choice " + next.getChoiceRank() + ".");
    recordStatus(application, previous, actorUserId);
  }

  private void startReview(ApplicationProgrammeChoice choice) {
    createAcademicReview(choice);
    choice.enterAcademicReview();
    choiceRepository.saveAndFlush(choice);
  }

  /**
   * Open faculty selection for an Admissions-assigned programme when the application has cleared
   * verification (ADR-0034). Otherwise verification clearance opens it through {@link #advance}.
   */
  @Transactional
  public boolean openAssignedProgramme(
      Application application, ApplicationProgrammeChoice assigned, UUID actorUserId) {
    if (assigned.getChoiceSource() != ProgrammeChoiceSource.ADMISSIONS_REASSIGNMENT)
      throw new IllegalArgumentException("Only an assigned programme can be opened this way.");
    if (!application.readyForAssignedProgrammeReview()) return false;
    ApplicationStatus previous = application.getStatus();
    startReview(assigned);
    application.enterAssignedProgrammeReview(
        "Faculty selection opened for Admissions-assigned programme "
            + assigned.getProgrammeCode()
            + ".");
    recordStatus(application, previous, actorUserId);
    return true;
  }

  /** The lowest-ranked open choice: applicant preferences first, then an Admissions assignment. */
  private ApplicationProgrammeChoice nextPreference(Application application) {
    return choiceRepository.findAllByApplicationIdOrderByChoiceRankAsc(application.getId()).stream()
        .filter(choice -> choice.getChoiceStatus() != ProgrammeChoiceStatus.REJECTED)
        .findFirst()
        .orElse(null);
  }

  private AcademicReview createAcademicReview(ApplicationProgrammeChoice choice) {
    return reviewRepository
        .findByApplicationIdAndProgrammeChoiceIdAndDeletedAtIsNull(
            choice.getApplication().getId(), choice.getId())
        .orElseGet(
            () -> {
              var hierarchy =
                  academicSetupCatalogueClient.getProgrammeHierarchy(choice.getProgrammeId());
              var owning = hierarchy.owningAcademicUnit();
              var highest = hierarchy.highestAcademicUnit();
              return reviewRepository.saveAndFlush(
                  new AcademicReview(
                      choice.getApplication(),
                      choice,
                      owning.id(),
                      owning.code(),
                      owning.name(),
                      highest.id(),
                      highest.code(),
                      highest.name(),
                      json(hierarchy.ancestorPath())));
            });
  }

  private void closeLowerChoices(
      Application application, ApplicationProgrammeChoice admittedChoice) {
    List<ApplicationProgrammeChoice> lowerChoices =
        choiceRepository.findAllByApplicationIdOrderByChoiceRankAsc(application.getId()).stream()
            .filter(choice -> choice.getChoiceRank() > admittedChoice.getChoiceRank())
            .toList();
    lowerChoices.forEach(
        choice ->
            choice.closeAfterHigherRankAdmission(
                "Closed because a higher-preference programme choice was admitted."));
    choiceRepository.saveAll(lowerChoices);
  }

  private void recordStatus(Application application, ApplicationStatus previous, UUID actorUserId) {
    if (previous == application.getStatus()) return;
    applicationStatusEventRepository.save(
        new ApplicationStatusEvent(
            application,
            previous,
            application.getStatus(),
            application.getStatusReason(),
            actorUserId));
  }

  private void requireAcademicUnitScope(CoreCurrentUserProfile profile, AcademicReview review) {
    if (!FacultySelection.mayRecommend(profile, review)) {
      throw new AccessDeniedException(
          "An active assignment in the programme hierarchy is required.");
    }
  }

  private Application application(UUID id) {
    return applicationRepository
        .lockActiveApplication(id)
        .orElseThrow(() -> new IllegalArgumentException("Application not found."));
  }

  private ApplicationProgrammeChoice choice(Application application, UUID choiceId) {
    ApplicationProgrammeChoice choice =
        choiceRepository
            .findById(choiceId)
            .orElseThrow(() -> new IllegalArgumentException("Programme choice not found."));
    if (!choice.getApplication().getId().equals(application.getId())) {
      throw new IllegalArgumentException("Programme choice does not belong to the application.");
    }
    return choice;
  }

  private boolean matches(RecommendationOutcome recommendation, DecisionOutcome decision) {
    return recommendation == RecommendationOutcome.RECOMMEND_ADMIT
            && decision == DecisionOutcome.ADMIT
        || recommendation == RecommendationOutcome.RECOMMEND_REJECT
            && decision == DecisionOutcome.REJECT;
  }

  private <T extends Enum<T>> T parseEnum(Class<T> type, String value, String label) {
    try {
      return Enum.valueOf(type, value.trim().toUpperCase(Locale.ROOT));
    } catch (RuntimeException exception) {
      throw new IllegalArgumentException("Unsupported " + label + ".", exception);
    }
  }

  private String required(String value) {
    if (value == null || value.isBlank())
      throw new IllegalArgumentException("A reason is required.");
    return value.trim();
  }

  private String json(Object value) {
    try {
      return objectMapper.writeValueAsString(value);
    } catch (JacksonException exception) {
      throw new IllegalStateException("Admissions evidence could not be serialized.", exception);
    }
  }
}
