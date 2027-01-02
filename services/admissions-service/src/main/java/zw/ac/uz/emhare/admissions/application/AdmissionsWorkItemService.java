package zw.ac.uz.emhare.admissions.application;

import jakarta.persistence.criteria.JoinType;
import jakarta.transaction.Transactional;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import zw.ac.uz.emhare.admissions.application.AdmissionsWorkItemViews.*;
import zw.ac.uz.emhare.admissions.domain.model.*;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.*;
import zw.ac.uz.emhare.admissions.integration.AcademicSetupCatalogueClient;
import zw.ac.uz.emhare.admissions.integration.CoreIdentityClient.CoreCurrentUserProfile;

/** Server-paginated rolling Admissions queue and complete case view. @author Tinashe K */
@Service
public class AdmissionsWorkItemService {
  private final ApplicationRepository applicationRepository;
  private final ApplicationProgrammeChoiceRepository choiceRepository;
  private final AcademicReviewRepository reviewRepository;
  private final AcademicRecommendationRepository recommendationRepository;
  private final ProgrammeChoiceDecisionRepository decisionRepository;
  private final AdmissionOfferRepository offerRepository;
  private final OfferConditionRepository conditionRepository;
  private final OfferResponseRepository responseRepository;
  private final OfferDocumentVersionRepository documentVersionRepository;
  private final OfferPublicationRepository publicationRepository;
  private final ApplicationStatusEventRepository statusEventRepository;
  private final ProgrammeReassignmentEventRepository reassignmentEventRepository;
  private final ApplicantApplicationWorkspaceService workspaceService;
  private final AdmissionsApplicationWorkflowProgressService progressService;
  private final ApplicationDuplicateCheckService duplicateCheckService;
  private final AcademicSetupCatalogueClient academicSetupCatalogueClient;

  public AdmissionsWorkItemService(
      ApplicationRepository applicationRepository,
      ApplicationProgrammeChoiceRepository choiceRepository,
      AcademicReviewRepository reviewRepository,
      AcademicRecommendationRepository recommendationRepository,
      ProgrammeChoiceDecisionRepository decisionRepository,
      AdmissionOfferRepository offerRepository,
      OfferConditionRepository conditionRepository,
      OfferResponseRepository responseRepository,
      OfferDocumentVersionRepository documentVersionRepository,
      OfferPublicationRepository publicationRepository,
      ApplicationStatusEventRepository statusEventRepository,
      ProgrammeReassignmentEventRepository reassignmentEventRepository,
      ApplicantApplicationWorkspaceService workspaceService,
      AdmissionsApplicationWorkflowProgressService progressService,
      ApplicationDuplicateCheckService duplicateCheckService,
      AcademicSetupCatalogueClient academicSetupCatalogueClient) {
    this.applicationRepository = applicationRepository;
    this.choiceRepository = choiceRepository;
    this.reviewRepository = reviewRepository;
    this.recommendationRepository = recommendationRepository;
    this.decisionRepository = decisionRepository;
    this.offerRepository = offerRepository;
    this.conditionRepository = conditionRepository;
    this.responseRepository = responseRepository;
    this.documentVersionRepository = documentVersionRepository;
    this.publicationRepository = publicationRepository;
    this.statusEventRepository = statusEventRepository;
    this.reassignmentEventRepository = reassignmentEventRepository;
    this.workspaceService = workspaceService;
    this.progressService = progressService;
    this.duplicateCheckService = duplicateCheckService;
    this.academicSetupCatalogueClient = academicSetupCatalogueClient;
  }

  @Transactional
  public WorkItemPage list(
      String search,
      String stage,
      UUID academicYearId,
      UUID intakeId,
      UUID applicationTypeId,
      UUID programmeId,
      String outcome,
      int page,
      int size,
      CoreCurrentUserProfile profile) {
    return list(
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
        java.util.Map.of());
  }

  @Transactional
  public WorkItemPage list(
      String search,
      String stage,
      UUID academicYearId,
      UUID intakeId,
      UUID applicationTypeId,
      UUID programmeId,
      String outcome,
      int page,
      int size,
      CoreCurrentUserProfile profile,
      java.util.Map<String, String> columns) {
    int safePage = Math.max(0, page);
    int safeSize = Math.min(100, Math.max(1, size));
    var unit = columns.get("academicUnitId");
    var registerColumns = AdmissionsRegisterColumns.cases(columns, false);
    var selection =
        "true".equals(columns.get("selection")) || unit != null || programmeId != null
            ? new FacultySelection.Scope(
                profile,
                unit == null ? null : UUID.fromString(unit),
                programmeId,
                FacultySelection.ranks(columns.get("choiceRanks")),
                registerColumns.takeProgrammeFilter())
            : null;
    var specification =
        filtered(search, stage, academicYearId, intakeId, applicationTypeId, outcome)
            .and(selection == null ? scope(profile) : selection.applications());
    return registerPage(specification, safePage, safeSize, registerColumns, selection, profile);
  }

  public Specification<Application> filtered(
      String search,
      String stage,
      UUID academicYearId,
      UUID intakeId,
      UUID applicationTypeId,
      String outcome) {
    return Specification.where(notDeleted())
        .and(search(search))
        .and(academicYear(academicYearId))
        .and(
            intakeId == null
                ? unrestricted()
                : (root, query, builder) -> builder.equal(root.get("intakeId"), intakeId))
        .and(equalsId("applicationType", "id", applicationTypeId))
        .and(outcome(outcome))
        .and(stage(stage));
  }

  @Transactional
  public WorkItemPage listMyTasks(
      String search, int page, int size, CoreCurrentUserProfile profile) {
    return listMyTasks(search, page, size, profile, java.util.Map.of());
  }

  @Transactional
  public WorkItemPage listMyTasks(
      String search,
      int page,
      int size,
      CoreCurrentUserProfile profile,
      java.util.Map<String, String> columns) {
    int safePage = Math.max(0, page);
    int safeSize = Math.min(100, Math.max(1, size));
    return registerPage(
        AdmissionsWorkflowTaskScope.forProfile(profile).and(search(search)),
        safePage,
        safeSize,
        AdmissionsRegisterColumns.cases(columns, true),
        null,
        profile);
  }

  private WorkItemPage registerPage(
      Specification<Application> scope,
      int safePage,
      int safeSize,
      AdmissionsRegisterColumns<Application> columns,
      FacultySelection.Scope selection,
      CoreCurrentUserProfile profile) {
    boolean includeContact =
        profile.hasCapability("ADMISSIONS_CASE_READ")
            || profile.hasCapability("ADMISSIONS_APPLICATION_REVIEW");
    var ordering = columns.defaultUnlessOrdered(Sort.by(Sort.Direction.DESC, "updatedAt", "id"));
    var result =
        applicationRepository.findAll(
            scope.and(columns), PageRequest.of(safePage, safeSize, ordering));
    java.util.Map<UUID, List<AcademicReview>> reviews =
        selection == null || result.isEmpty()
            ? java.util.Map.of()
            : selection.reviews(reviewRepository, result.stream().map(Application::getId).toList());
    return new WorkItemPage(
        result.stream()
            .map(
                application ->
                    row(
                        application,
                        includeContact,
                        selection == null
                            ? null
                            : reviews.getOrDefault(application.getId(), List.of())))
            .toList(),
        safePage,
        safeSize,
        result.getTotalElements(),
        result.getTotalPages());
  }

  @Transactional
  public void prepareVerification(UUID applicationId, CoreCurrentUserProfile profile) {
    Application application =
        applicationRepository
            .findById(applicationId)
            .orElseThrow(() -> new IllegalArgumentException("Application not found."));
    requireCaseScope(profile, application, null);
    workspaceService.requireQualificationVerificationAccess(applicationId, profile);
    workspaceService.staffWorkspace(applicationId);
  }

  private static OfferDocumentVersionView documentView(OfferDocumentVersion document) {
    return new OfferDocumentVersionView(
        document.getId(),
        document.getDocumentVersion(),
        document.getStatus().name(),
        document.getGeneratedDocumentId(),
        document.getDocumentNumber(),
        document.getChecksumSha256(),
        document.getRequestedAt(),
        document.getStoredAt(),
        document.getFailureReason());
  }

  private List<OfferDocumentVersionView> documentSummary(AdmissionOffer offer) {
    var latest =
        documentVersionRepository.findFirstByOfferIdAndDeletedAtIsNullOrderByDocumentVersionDesc(
            offer.getId());
    var current = offer.getCurrentDocumentVersion();
    var result = new ArrayList<OfferDocumentVersionView>();
    latest.map(AdmissionsWorkItemService::documentView).ifPresent(result::add);
    if (current != null && latest.map(row -> !row.getId().equals(current.getId())).orElse(true))
      result.add(documentView(current));
    return List.copyOf(result);
  }

  public record DocumentPage(List<OfferDocumentVersionView> items, long totalElements) {}

  @Transactional
  public OfferDocumentVersionView offerDocument(
      UUID applicationId, UUID offerId, UUID documentId, CoreCurrentUserProfile profile) {
    requireReadableCase(applicationId, profile);
    return documentVersionRepository
        .findByIdAndOfferIdAndOfferApplicationIdAndDeletedAtIsNull(
            documentId, offerId, applicationId)
        .map(AdmissionsWorkItemService::documentView)
        .orElseThrow(() -> new IllegalArgumentException("Offer document unavailable."));
  }

  @Transactional
  public DocumentPage offerDocuments(
      UUID applicationId, UUID offerId, int page, int size, CoreCurrentUserProfile profile) {
    requireReadableCase(applicationId, profile);
    var documents =
        documentVersionRepository
            .findByOfferIdAndOfferApplicationIdAndDeletedAtIsNullOrderByDocumentVersionDesc(
                offerId,
                applicationId,
                zw.ac.uz.emhare.common.persistence.RegisterQuery.page(page, size));
    return new DocumentPage(
        documents.map(AdmissionsWorkItemService::documentView).getContent(),
        documents.getTotalElements());
  }

  @Transactional
  public WorkItemCase get(UUID applicationId, CoreCurrentUserProfile profile) {
    var readableCase = requireReadableCase(applicationId, profile);
    Application application = readableCase.application();
    AcademicReview review = readableCase.review();
    AcademicRecommendation recommendation =
        review == null
            ? null
            : recommendationRepository
                .findAllByAcademicReviewIdAndDeletedAtIsNullOrderByRecommendationSequenceDesc(
                    review.getId())
                .stream()
                .findFirst()
                .orElse(null);
    ProgrammeChoiceDecision decision =
        decisionRepository
            .findAllByApplicationIdAndDeletedAtIsNullOrderByDecidedAtDesc(applicationId)
            .stream()
            .findFirst()
            .orElse(null);
    AdmissionOffer offer =
        offerRepository
            .findAllByApplicationIdAndDeletedAtIsNullOrderByCreatedAtDesc(applicationId)
            .stream()
            .findFirst()
            .orElse(null);
    AdmissionOfferSummary offerSummary =
        offer == null
            ? null
            : AdmissionOfferSummary.from(
                offer,
                conditionRepository.findAllByOfferIdAndDeletedAtIsNullOrderByConditionCodeAsc(
                    offer.getId()),
                responseRepository.findByOfferId(offer.getId()).orElse(null));
    var documents = offer == null ? List.<OfferDocumentVersionView>of() : documentSummary(offer);
    List<OfferPublicationView> publications =
        offer == null
            ? List.of()
            : publicationRepository
                .findAllByOfferIdAndDeletedAtIsNullOrderByPublicationSequenceDesc(offer.getId())
                .stream()
                .map(
                    publication ->
                        new OfferPublicationView(
                            publication.getId(),
                            publication.getDocumentVersion().getId(),
                            publication.getPublicationSequence(),
                            publication.getPortalPublishedAt(),
                            publication.getPublishedByUserId(),
                            publication.getEmailDeliveryStatus().name(),
                            publication.getEmailStatusAt(),
                            publication.getEmailFailureReason(),
                            publication.isCurrentPublication(),
                            publication.getSupersededAt(),
                            publication.getPostalDispatches().stream()
                                .map(PostalDispatchView::from)
                                .toList()))
                .toList();
    List<AuditEventView> audit =
        statusEventRepository.findAllByApplicationIdOrderByChangedAtDesc(applicationId).stream()
            .map(
                event ->
                    new AuditEventView(
                        event.getId(),
                        event.getFromStatus() == null ? null : event.getFromStatus().name(),
                        event.getToStatus().name(),
                        event.getReason(),
                        event.getChangedByUserId(),
                        event.getChangedAt()))
            .toList();
    List<ProgrammeReassignmentView> reassignments =
        reassignmentEventRepository.findAllByApplicationIdOrderByRoutedAtAsc(applicationId).stream()
            .map(
                event ->
                    new ProgrammeReassignmentView(
                        event.getId(),
                        event.getRejectedProgrammeChoice().getId(),
                        event.getSelectedProgrammeChoice() == null
                            ? null
                            : event.getSelectedProgrammeChoice().getId(),
                        event.getOutcome().name(),
                        event.getEvidenceJson(),
                        event.getRoutedByUserId(),
                        event.getRoutedAt()))
            .toList();
    List<ProgrammeReviewView> programmeReviews = programmeReviews(application, offer, profile);
    return new WorkItemCase(
        profile.hasCapability("ADMISSIONS_APPLICATION_REVIEW")
            ? workspaceService.staffWorkspace(applicationId)
            : profile.hasCapability("ADMISSIONS_CASE_READ")
                    && profile.hasCapability("ADMISSIONS_REFERENCE_VERIFY")
                ? workspaceService.inspectCase(application, true)
                : workspaceService.inspectCase(application),
        reviewView(review),
        recommendationView(recommendation),
        decisionView(decision),
        offerSummary,
        documents,
        publications,
        audit,
        reassignments,
        caseBlockers(application, offer),
        availableActions(application, programmeReviews, offer, profile),
        programmeReviews);
  }

  private WorkItemRow row(
      Application application, boolean includeContact, List<AcademicReview> selectionReviews) {
    var choices =
        selectionReviews == null
            ? List.<ApplicationProgrammeChoice>of()
            : selectionReviews.stream().map(AcademicReview::getProgrammeChoice).toList();
    var choice =
        selectionReviews == null
            ? activeChoice(application.getId())
            : choices.stream().findFirst().orElse(null);
    AdmissionOffer offer =
        offerRepository
            .findAllByApplicationIdAndDeletedAtIsNullOrderByCreatedAtDesc(application.getId())
            .stream()
            .findFirst()
            .orElse(null);
    String currentStage = progressService.progress(application.getId()).currentStageCode();
    return new WorkItemRow(
        application.getId(),
        application.getApplicationNumber(),
        application.getApplicant().getApplicantNumber(),
        application.getApplicant().getDisplayName(),
        includeContact ? application.getApplicant().getPrimaryPhone() : null,
        application.getIntakeId(),
        application.getIntakeCode(),
        application.getApplicationType().getId(),
        application.getApplicationType().getName(),
        choice == null ? null : choice.getProgrammeId(),
        choice == null ? null : choice.getProgrammeCode(),
        choice == null ? null : choice.getProgrammeName(),
        choice == null ? null : choice.getChoiceRank(),
        choices.stream()
            .map(
                item ->
                    new SelectionChoice(
                        item.getChoiceRank(), item.getProgrammeCode(), item.getProgrammeName()))
            .toList(),
        application.getCalculatedTotalPoints(),
        paymentState(application),
        currentStage,
        outcome(application, offer),
        blockers(application, offer),
        application.getUpdatedAt());
  }

  private ApplicationProgrammeChoice activeChoice(UUID applicationId) {
    List<ApplicationProgrammeChoice> choices =
        choiceRepository.findAllByApplicationIdOrderByChoiceRankAsc(applicationId);
    return choices.stream()
        .filter(
            choice ->
                choice.getChoiceStatus() == ProgrammeChoiceStatus.ADMITTED
                    || choice.getChoiceStatus() == ProgrammeChoiceStatus.OFFERED
                    || choice.getChoiceStatus() == ProgrammeChoiceStatus.CONVERTED
                    || choice.getChoiceStatus() == ProgrammeChoiceStatus.UNDER_ACADEMIC_REVIEW)
        .findFirst()
        .orElseGet(
            () ->
                choices.stream()
                    .filter(choice -> choice.getChoiceStatus() != ProgrammeChoiceStatus.REJECTED)
                    .findFirst()
                    .orElse(null));
  }

  private List<String> blockers(Application application, AdmissionOffer offer) {
    List<String> blockers = new ArrayList<>();
    if (application.getStatus() == ApplicationStatus.DRAFT)
      blockers.add("Application has not been submitted.");
    if (application.isPaymentRequired()
        && application.getPaymentConfirmedAt() == null
        && application.getPaymentOverrideByUserId() == null) {
      blockers.add("Application fee is not confirmed or waived.");
    }
    if (application.getStatus() == ApplicationStatus.INCOMPLETE)
      blockers.add("Applicant correction is required.");
    if (offer != null && offer.isAmendmentPending())
      blockers.add("The replacement offer letter must be published before response.");
    return List.copyOf(blockers);
  }

  private List<String> caseBlockers(Application application, AdmissionOffer offer) {
    List<String> blockers = new ArrayList<>(blockers(application, offer));
    if (application.getStatus() == ApplicationStatus.SUBMITTED) {
      ApplicationDuplicateCheckService.DuplicateCheckResult duplicateCheck =
          duplicateCheckService.check(application);
      if (!duplicateCheck.passed()) {
        blockers.add(duplicateCheck.summary());
      }
    }
    return List.copyOf(blockers);
  }

  private List<String> availableActions(
      Application application,
      List<ProgrammeReviewView> programmeReviews,
      AdmissionOffer offer,
      CoreCurrentUserProfile profile) {
    List<String> actions = new ArrayList<>();
    programmeReviews.stream()
        .flatMap(programme -> programme.actions().stream())
        .distinct()
        .forEach(actions::add);
    if (profile.hasEffectivePermission("ADMISSIONS_PROGRAMME_ASSIGN")
        && offer == null
        && application.permitsProgrammeAssignment()) {
      actions.add("ASSIGN_PROGRAMME");
    }
    if (profile.hasEffectivePermission("ADMISSIONS_OFFER_MANAGE")
        && offer != null
        && (offer.getStatus() == OfferStatus.DRAFT || offer.getStatus() == OfferStatus.SENT)) {
      actions.add("UPDATE_OFFER");
      actions.add("GENERATE_OFFER_DOCUMENT");
      if (offer.getCurrentDocumentVersion() != null
          && offer.getOfferType() != null
          && offer.getAcceptanceDeadline() != null
          && offer.getCommencementDate() != null) actions.add("PUBLISH_AND_SEND");
      if (offer.getCurrentPublication() != null
          && (offer.getCurrentPublication().getEmailDeliveryStatus()
                  == OfferEmailDeliveryStatus.FAILED
              || offer.getCurrentPublication().getEmailDeliveryStatus()
                  == OfferEmailDeliveryStatus.BOUNCED)) actions.add("RETRY_EMAIL");
    }
    return List.copyOf(actions);
  }

  public ReadableCase requireReadableCase(UUID applicationId, CoreCurrentUserProfile profile) {
    Application application =
        applicationRepository
            .findById(applicationId)
            .orElseThrow(() -> new IllegalArgumentException("Application not found."));
    List<AcademicReview> reviews =
        reviewRepository.findAllByApplicationIdAndDeletedAtIsNullOrderByCreatedAtDesc(
            applicationId);
    AcademicReview review = requireCaseScope(profile, application, reviews);
    return new ReadableCase(application, review);
  }

  public record ReadableCase(Application application, AcademicReview review) {}

  /**
   * Central and research readers see every case; faculty staff see a case while one of its
   * programmes is open for review in their units (ADR-0034). Returns the review to present first.
   */
  private AcademicReview requireCaseScope(
      CoreCurrentUserProfile profile, Application application, List<AcademicReview> reviews) {
    AcademicReview latest = reviews.isEmpty() ? null : reviews.getFirst();
    if (FacultySelection.central(profile)) return latest;
    if (application.isResearchCase() && profile.hasCapability("ADMISSIONS_RESEARCH_CASE_READ"))
      return latest;
    if (application.getStatus() == ApplicationStatus.UNDER_ACADEMIC_REVIEW) {
      for (AcademicReview review : reviews) {
        if (isOpen(review) && isAcademicReviewer(profile, review)) return review;
      }
    }
    throw new AccessDeniedException("The application is outside the assigned academic unit.");
  }

  private static boolean isOpen(AcademicReview review) {
    return review.getStatus() != AcademicReviewStatus.COMPLETED
        && review.getStatus() != AcademicReviewStatus.CANCELLED;
  }

  /** Each programme on the case with its review, latest recommendation and the caller's actions. */
  private List<ProgrammeReviewView> programmeReviews(
      Application application, AdmissionOffer offer, CoreCurrentUserProfile profile) {
    boolean central = FacultySelection.central(profile);
    List<ProgrammeReviewView> views = new ArrayList<>();
    for (ApplicationProgrammeChoice choice :
        choiceRepository.findAllByApplicationIdOrderByChoiceRankAsc(application.getId())) {
      if (choice.isDeleted()) continue;
      AcademicReview review =
          reviewRepository
              .findByApplicationIdAndProgrammeChoiceIdAndDeletedAtIsNull(
                  application.getId(), choice.getId())
              .orElse(null);
      AcademicRecommendation recommendation =
          review == null
              ? null
              : recommendationRepository
                  .findAllByAcademicReviewIdAndDeletedAtIsNullOrderByRecommendationSequenceDesc(
                      review.getId())
                  .stream()
                  .findFirst()
                  .orElse(null);
      boolean reviewer = review != null && isAcademicReviewer(profile, review);
      List<String> actions =
          choiceActions(application, choice, review, recommendation, offer, profile);
      views.add(
          new ProgrammeReviewView(
              choice.getId(),
              choice.getChoiceRank(),
              choice.getProgrammeCode(),
              choice.getProgrammeName(),
              choice.getOwningAcademicUnitName(),
              choice.getChoiceStatus().name(),
              reviewView(review),
              recommendationView(recommendation),
              central || reviewer,
              actions));
    }
    return List.copyOf(views);
  }

  /** What the caller may do on one programme: recommend, decide, return or reverse a rejection. */
  private List<String> choiceActions(
      Application application,
      ApplicationProgrammeChoice choice,
      AcademicReview review,
      AcademicRecommendation recommendation,
      AdmissionOffer offer,
      CoreCurrentUserProfile profile) {
    List<String> actions = new ArrayList<>();
    if (review != null
        && isAcademicReviewer(profile, review)
        && review.canRecordRecommendation(profile.user().id())
        && (recommendation == null
            || recommendation.getReviewStatus() == AcademicRecommendationReviewStatus.RETURNED)) {
      actions.add("RECORD_ACADEMIC_RECOMMENDATION");
    }
    if (review != null
        && AdmissionDecisionScope.forProfile(profile).allows(review)
        && isOpen(review)
        && recommendation != null
        && recommendation.getReviewStatus() == AcademicRecommendationReviewStatus.PENDING
        && !decisionRepository.existsByProgrammeChoiceIdAndDeletedAtIsNull(choice.getId())) {
      actions.add("RECORD_ADMISSION_DECISION");
      actions.add("RETURN_ACADEMIC_RECOMMENDATION");
    }
    if (profile.hasEffectivePermission("ADMISSIONS_DECISION_REVERSE")
        && choice.getChoiceStatus() == ProgrammeChoiceStatus.REJECTED
        && offer == null
        && application.permitsRejectionReversal()) {
      actions.add("REVERSE_PROGRAMME_REJECTION");
    }
    return List.copyOf(actions);
  }

  private boolean isAcademicReviewer(CoreCurrentUserProfile profile, AcademicReview review) {
    return FacultySelection.mayRecommend(profile, review);
  }

  private AcademicReviewView reviewView(AcademicReview review) {
    return review == null
        ? null
        : new AcademicReviewView(
            review.getId(),
            review.getProgrammeChoice().getId(),
            review.getStatus().name(),
            review.getRecommendationAcademicUnitId(),
            review.getRecommendationAcademicUnitName(),
            review.getClaimedByUserId(),
            review.getClaimedAt(),
            review.getCompletedAt(),
            review.getVersion());
  }

  private AcademicRecommendationView recommendationView(AcademicRecommendation recommendation) {
    return recommendation == null
        ? null
        : new AcademicRecommendationView(
            recommendation.getId(),
            recommendation.getRecommendation().name(),
            recommendation.getReason(),
            recommendation.getRecommendedByUserId(),
            recommendation.getRecommendedAt(),
            recommendation.getReviewStatus().name());
  }

  private AdmissionDecisionView decisionView(ProgrammeChoiceDecision decision) {
    return decision == null
        ? null
        : new AdmissionDecisionView(
            decision.getId(),
            decision.getDecision().name(),
            decision.getReason(),
            decision.getDecidedByUserId(),
            decision.getDecidedAt());
  }

  private String paymentState(Application application) {
    if (!application.isPaymentRequired()) return "NOT_REQUIRED";
    if (application.getPaymentConfirmedAt() != null) return "PAID";
    if (application.getPaymentOverrideByUserId() != null) return "WAIVED";
    return "PENDING";
  }

  private String outcome(Application application, AdmissionOffer offer) {
    return offer == null ? application.getStatus().name() : offer.getStatus().name();
  }

  private Specification<Application> notDeleted() {
    return (root, query, builder) -> builder.isNull(root.get("deletedAt"));
  }

  private Specification<Application> search(String value) {
    if (value == null || value.isBlank()) return unrestricted();
    String pattern = "%" + value.trim().toLowerCase(Locale.ROOT) + "%";
    return (root, query, builder) -> {
      var applicant = root.join("applicant", JoinType.INNER);
      var displayName =
          builder.concat(
              builder.concat(applicant.get("firstName"), " "), applicant.get("lastName"));
      return builder.or(
          builder.like(builder.lower(root.get("applicationNumber")), pattern),
          builder.like(builder.lower(displayName), pattern),
          builder.like(builder.lower(applicant.get("primaryEmail")), pattern));
    };
  }

  /** Intake-based applications carry their own academic year; cycle-based ones use the cycle's. */
  private Specification<Application> academicYear(UUID academicYearId) {
    if (academicYearId == null) return unrestricted();
    List<UUID> intakeIds = academicSetupCatalogueClient.getIntakeIdsForAcademicYear(academicYearId);
    return (root, query, builder) -> {
      var cycle = root.join("admissionCycle", jakarta.persistence.criteria.JoinType.LEFT);
      var recordedYear = root.get("intakeAcademicYearId");
      var cycleYear = cycle.get("academicYearId");
      var yearMatches =
          builder.or(
              builder.equal(recordedYear, academicYearId),
              builder.equal(cycleYear, academicYearId));
      if (intakeIds.isEmpty()) return yearMatches;
      // Older intake applications may still be waiting for the academic-year backfill.
      return builder.or(
          yearMatches,
          builder.and(
              builder.isNull(recordedYear),
              builder.isNull(cycleYear),
              root.get("intakeId").in(intakeIds)));
    };
  }

  private Specification<Application> equalsId(String relation, String property, UUID value) {
    return value == null
        ? unrestricted()
        : (root, query, builder) -> builder.equal(root.get(relation).get(property), value);
  }

  private Specification<Application> outcome(String value) {
    if (value == null || value.isBlank()) return unrestricted();
    try {
      ApplicationStatus status = ApplicationStatus.valueOf(value.trim().toUpperCase(Locale.ROOT));
      return (root, query, builder) -> builder.equal(root.get("status"), status);
    } catch (IllegalArgumentException ignored) {
      return (root, query, builder) -> builder.disjunction();
    }
  }

  private Specification<Application> stage(String value) {
    if (value == null || value.isBlank()) return unrestricted();
    EnumSet<ApplicationStatus> statuses =
        switch (value.trim().toUpperCase(Locale.ROOT)) {
          case "VERIFICATION" ->
              EnumSet.of(
                  ApplicationStatus.DRAFT,
                  ApplicationStatus.SUBMITTED,
                  ApplicationStatus.PAYMENT_PENDING,
                  ApplicationStatus.INCOMPLETE,
                  ApplicationStatus.UNDER_REVIEW,
                  ApplicationStatus.ELIGIBLE,
                  ApplicationStatus.NOT_ELIGIBLE);
          case "ACADEMIC_REVIEW" -> EnumSet.of(ApplicationStatus.UNDER_ACADEMIC_REVIEW);
          case "ADMISSION_DECISION" ->
              EnumSet.of(
                  ApplicationStatus.UNDER_ACADEMIC_REVIEW,
                  ApplicationStatus.ADMITTED,
                  ApplicationStatus.REJECTED);
          case "OFFER" -> EnumSet.of(ApplicationStatus.ADMITTED, ApplicationStatus.OFFERED);
          case "RESPONSE" ->
              EnumSet.of(
                  ApplicationStatus.OFFERED,
                  ApplicationStatus.ACCEPTED,
                  ApplicationStatus.DECLINED,
                  ApplicationStatus.CONVERTED);
          default -> EnumSet.noneOf(ApplicationStatus.class);
        };
    return (root, query, builder) ->
        statuses.isEmpty() ? builder.disjunction() : root.get("status").in(statuses);
  }

  private Specification<Application> scope(CoreCurrentUserProfile profile) {
    if (FacultySelection.central(profile)) return unrestricted();
    var selection = FacultySelection.current(profile, null, null);
    if (profile.hasCapability("ADMISSIONS_RESEARCH_CASE_READ"))
      return selection.or((root, query, builder) -> builder.isTrue(root.get("researchCase")));
    return selection;
  }

  private Specification<Application> unrestricted() {
    return (root, query, builder) -> builder.conjunction();
  }
}
