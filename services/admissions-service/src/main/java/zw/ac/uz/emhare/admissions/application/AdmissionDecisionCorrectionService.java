package zw.ac.uz.emhare.admissions.application;

import java.time.*;
import java.util.*;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import zw.ac.uz.emhare.admissions.domain.model.*;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.*;
import zw.ac.uz.emhare.admissions.integration.AdmissionsIntegrationOutboxService;
import zw.ac.uz.emhare.admissions.integration.CoreIdentityClient.CoreCurrentUserProfile;

/** Reopens an erroneous admissions outcome with the original evidence intact. @author Tinashe K */
@Service
@Transactional
public class AdmissionDecisionCorrectionService {
  public record View(
      UUID id,
      String originalStatus,
      String state,
      String evidence,
      UUID requestedBy,
      Instant requestedAt,
      UUID decidedBy,
      Instant decidedAt,
      String decisionReason,
      AdmissionDecisionCorrection.Acknowledgement registry,
      AdmissionDecisionCorrection.Acknowledgement finance) {}

  private final ApplicationRepository applications;
  private final AdmissionDecisionCorrectionRepository corrections;
  private final AdmissionOfferRepository offers;
  private final OfferStatusEventRepository offerHistory;
  private final ApplicationStatusEventRepository history;
  private final AcademicReviewRepository reviews;
  private final ApplicationClearanceRepository clearances;
  private final ProgrammeChoiceDecisionRepository decisions;
  private final ApplicationEvaluationRepository evaluations;
  private final ApplicantApplicationWorkspaceService workspace;
  private final AdmissionsIntegrationOutboxService events;
  private final AdmissionCorrectionRegister register;
  private final Clock clock;

  public AdmissionDecisionCorrectionService(
      ApplicationRepository applications,
      AdmissionDecisionCorrectionRepository corrections,
      AdmissionOfferRepository offers,
      OfferStatusEventRepository offerHistory,
      ApplicationStatusEventRepository history,
      AcademicReviewRepository reviews,
      ApplicationClearanceRepository clearances,
      ProgrammeChoiceDecisionRepository decisions,
      ApplicationEvaluationRepository evaluations,
      ApplicantApplicationWorkspaceService workspace,
      AdmissionsIntegrationOutboxService events,
      Clock clock,
      AdmissionCorrectionRegister register) {
    this.register = register;
    this.applications = applications;
    this.corrections = corrections;
    this.offers = offers;
    this.offerHistory = offerHistory;
    this.history = history;
    this.reviews = reviews;
    this.clearances = clearances;
    this.decisions = decisions;
    this.evaluations = evaluations;
    this.workspace = workspace;
    this.events = events;
    this.clock = clock;
  }

  public record History(List<View> items, long totalElements, View pending) {}

  public History list(
      UUID caseId,
      CoreCurrentUserProfile staff,
      int page,
      int size,
      Map<String, String> parameters) {
    if (!staff.hasCapability("ADMISSIONS_DECISION_CORRECTION_REQUEST")
        && !staff.hasCapability("ADMISSIONS_DECISION_CORRECTION_APPROVE"))
      throw new AccessDeniedException("Correction access is required.");
    scopedCase(caseId, staff);
    var result = register.history(caseId, page, size, parameters);
    var pending =
        corrections
            .findFirstByApplicationIdAndStateInOrderByRequestedAtDesc(
                caseId, List.of("PENDING", "AWAITING_REGISTRY", "AWAITING_FINANCE"))
            .map(this::view)
            .orElse(null);
    return new History(
        result.stream().map(this::view).toList(), result.getTotalElements(), pending);
  }

  public View request(UUID caseId, UUID requestId, String evidence, CoreCurrentUserProfile staff) {
    if (!staff.hasCapability("ADMISSIONS_DECISION_CORRECTION_REQUEST"))
      throw new AccessDeniedException("Correction request permission is required.");
    var application = scopedCase(caseId, staff);
    var previous = corrections.findByApplicationIdAndRequestId(caseId, requestId);
    if (previous.isPresent()) {
      var row = previous.get();
      if (!row.requestedBy().equals(staff.user().id()) || !row.evidence().equals(evidence.strip()))
        throw new IllegalStateException(
            "This request identifier was used for a different correction.");
      return view(row);
    }
    if (corrections.existsByApplicationIdAndStateIn(
        caseId, List.of("PENDING", "AWAITING_REGISTRY", "AWAITING_FINANCE")))
      throw new IllegalStateException("An earlier correction is still open.");
    return view(
        corrections.saveAndFlush(
            new AdmissionDecisionCorrection(
                caseId,
                requestId,
                application.getStatus(),
                application.getVersion(),
                evidence,
                staff.user().id(),
                clock.instant())));
  }

  public View decide(
      UUID caseId, UUID id, boolean approve, String reason, CoreCurrentUserProfile staff) {
    if (!staff.hasCapability("ADMISSIONS_DECISION_CORRECTION_APPROVE"))
      throw new AccessDeniedException("Correction approval permission is required.");
    var application = scopedCase(caseId, staff);
    var correction =
        corrections
            .findByApplicationIdAndId(caseId, id)
            .orElseThrow(() -> new IllegalArgumentException("Correction not found."));
    if (!"PENDING".equals(correction.state())) {
      boolean previouslyApproved = !"REJECTED".equals(correction.state());
      if (approve != previouslyApproved)
        throw new IllegalStateException("A different decision already exists.");
      return view(correction);
    }
    if (approve
        && (application.getVersion() != correction.applicationVersion()
            || application.getStatus() != correction.originalStatus()))
      throw new IllegalStateException(
          "The application changed. Reject the stale request and review the current outcome.");
    var lockedOffers = offers.lockForApplicationWithdrawal(caseId);
    var actor = staff.user().id();
    var now = clock.instant();
    boolean registry =
        application.getStatus() == ApplicationStatus.CONVERTED
            || lockedOffers.stream().anyMatch(offer -> offer.getConversionRequestedAt() != null);
    correction.decide(approve, reason, actor, now, registry);
    corrections.saveAndFlush(correction);
    if (!approve || registry) return view(correction);

    retirePriorOutcome(caseId, lockedOffers, actor, reason, now);
    application.reopenForApprovedCorrection(correction);
    applications.saveAndFlush(application);
    workspace.restoreSubmittedPreferences(application, actor);
    workspace.reopenQualificationsForApplicantCorrection(caseId);
    history.save(
        new ApplicationStatusEvent(
            application, correction.originalStatus(), ApplicationStatus.DRAFT, reason, actor));
    events.enqueueDecisionCorrectionNotification(application, correction.getId());
    return view(correction);
  }

  void retirePriorOutcome(
      UUID caseId, List<AdmissionOffer> lockedOffers, UUID actor, String reason, Instant now) {
    for (var offer : lockedOffers) {
      var previous = offer.getStatus();
      if (offer.withdrawWithApplication(actor, reason)) {
        offers.saveAndFlush(offer);
        offerHistory.save(
            new OfferStatusEvent(offer, previous, offer.getStatus(), reason, actor, now));
        events.enqueueCurrentOfferPublicationStatus(offer);
      }
    }
    reviews
        .findAllByApplicationIdAndDeletedAtIsNullOrderByCreatedAtDesc(caseId)
        .forEach(
            review -> {
              if (review.getStatus() != AcademicReviewStatus.CANCELLED
                  && review.getStatus() != AcademicReviewStatus.COMPLETED) review.cancel(now);
              review.markDeleted(actor);
            });
    // Prior versions remain available in the audit history and retain their original foreign keys.
    decisions
        .findAllByApplicationIdAndDeletedAtIsNullOrderByDecidedAtDesc(caseId)
        .forEach(row -> row.markDeleted(actor));
    evaluations
        .findAllByApplicationIdAndDeletedAtIsNullOrderByEvaluatedAtDesc(caseId)
        .forEach(row -> row.markDeleted(actor));
    clearances
        .findByApplicationIdAndOutcomeAndDeletedAtIsNull(
            caseId, ApplicationClearanceOutcome.CONFIRMED)
        .ifPresent(clearance -> clearance.invalidate(actor, reason, now));
  }

  Application scopedCase(UUID id, CoreCurrentUserProfile staff) {
    var application =
        applications
            .lockActiveApplication(id)
            .orElseThrow(() -> new IllegalArgumentException("Application not found."));
    if (!staff.hasCapability("ADMISSIONS_APPLICATION_REVIEW")
        && !staff.hasCapability("ADMISSIONS_CASE_READ")
        && !(application.isResearchCase() && staff.hasCapability("ADMISSIONS_RESEARCH_CASE_READ")))
      throw new AccessDeniedException("This case is outside your assignment.");
    return application;
  }

  private View view(AdmissionDecisionCorrection row) {
    return new View(
        row.getId(),
        row.originalStatus().name(),
        row.state(),
        row.evidence(),
        row.requestedBy(),
        row.requestedAt(),
        row.decidedBy(),
        row.decidedAt(),
        row.decisionReason(),
        row.acknowledgement(true),
        row.acknowledgement(false));
  }
}
