package zw.ac.uz.emhare.admissions.application;

import java.time.Clock;
import java.util.UUID;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import zw.ac.uz.emhare.admissions.domain.model.*;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.*;
import zw.ac.uz.emhare.admissions.integration.AdmissionsIntegrationOutboxService;
import zw.ac.uz.emhare.admissions.integration.CoreIdentityClient.CoreCurrentUserProfile;

/**
 * Keeps withdrawal decisions, capacity, case history and notification together. @author Tinashe K
 */
@Service
@Transactional
public class ApplicationWithdrawalService {
  private final ApplicationRepository applications;
  private final AdmissionOfferRepository offers;
  private final OfferStatusEventRepository offerHistory;
  private final ApplicationStatusEventRepository history;
  private final AcademicReviewRepository reviews;
  private final AdmissionsIntegrationOutboxService events;
  private final Clock clock;

  public ApplicationWithdrawalService(
      ApplicationRepository applications,
      AdmissionOfferRepository offers,
      OfferStatusEventRepository offerHistory,
      ApplicationStatusEventRepository history,
      AcademicReviewRepository reviews,
      AdmissionsIntegrationOutboxService events,
      Clock clock) {
    this.applications = applications;
    this.offers = offers;
    this.offerHistory = offerHistory;
    this.history = history;
    this.reviews = reviews;
    this.events = events;
    this.clock = clock;
  }

  public void request(UUID caseId, UUID applicantUserId, String reason) {
    var application = lock(caseId);
    if (application.requestWithdrawal(applicantUserId, reason, clock.instant()))
      history.save(
          new ApplicationStatusEvent(
              application,
              application.getStatus(),
              application.getStatus(),
              "Applicant requested withdrawal. See the recorded request.",
              applicantUserId));
  }

  public void decide(UUID caseId, CoreCurrentUserProfile staff, String authority) {
    var application = lock(caseId);
    if (!staff.hasCapability("ADMISSIONS_APPLICATION_WITHDRAW")
        || !(staff.hasCapability("ADMISSIONS_CASE_READ")
            || staff.hasCapability("ADMISSIONS_APPLICATION_REVIEW")
            || (application.isResearchCase()
                && staff.hasCapability("ADMISSIONS_RESEARCH_CASE_READ"))))
      throw new AccessDeniedException("Withdrawal requires the case scope and withdrawal duty.");
    var actor = staff.user().id();
    var previous = application.getStatus();
    var now = clock.instant();
    if (!application.recordWithdrawal(actor, authority, now)) return;
    applications.saveAndFlush(application);
    for (var offer : offers.lockForApplicationWithdrawal(caseId)) {
      var oldStatus = offer.getStatus();
      if (offer.withdrawWithApplication(actor, authority.trim())) {
        offerHistory.save(
            new OfferStatusEvent(
                offer, oldStatus, offer.getStatus(), authority.trim(), actor, now));
        events.enqueueCurrentOfferPublicationStatus(offer);
      }
    }
    reviews.findAllByApplicationIdAndDeletedAtIsNullOrderByCreatedAtDesc(caseId).stream()
        .filter(
            review ->
                review.getStatus() != AcademicReviewStatus.COMPLETED
                    && review.getStatus() != AcademicReviewStatus.CANCELLED)
        .forEach(review -> review.cancel(now));
    history.save(
        new ApplicationStatusEvent(
            application, previous, ApplicationStatus.WITHDRAWN, authority.trim(), actor));
    events.enqueueApplicationWithdrawalNotification(application);
  }

  private Application lock(UUID id) {
    return applications
        .lockActiveApplication(id)
        .orElseThrow(() -> new IllegalArgumentException("Application not found."));
  }
}
