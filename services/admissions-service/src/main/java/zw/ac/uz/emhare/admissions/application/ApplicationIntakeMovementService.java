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
import zw.ac.uz.emhare.admissions.integration.http.RegistryOwnershipHttpService;

/**
 * Moves one original case in its own transaction, including its catalogue and notification. @author
 * Tinashe K
 */
@Service
public class ApplicationIntakeMovementService {
  public record Result(
      UUID applicationId,
      UUID movementId,
      UUID destination,
      String feeDisposition,
      Instant movedAt) {}

  private final ApplicationIntakeMovementRepository movements;
  private final AdmissionDecisionCorrectionService casework;
  private final AdmissionOfferRepository offers;
  private final AdmissionsApplicationService admissions;
  private final RegistryOwnershipHttpService registry;
  private final ApplicationStatusEventRepository history;
  private final ApplicantApplicationWorkspaceService workspace;
  private final AdmissionsIntegrationOutboxService events;
  private final Clock clock;

  public ApplicationIntakeMovementService(
      ApplicationIntakeMovementRepository movements,
      AdmissionDecisionCorrectionService casework,
      AdmissionOfferRepository offers,
      AdmissionsApplicationService admissions,
      RegistryOwnershipHttpService registry,
      ApplicationStatusEventRepository history,
      ApplicantApplicationWorkspaceService workspace,
      AdmissionsIntegrationOutboxService events,
      Clock clock) {
    this.movements = movements;
    this.casework = casework;
    this.offers = offers;
    this.admissions = admissions;
    this.registry = registry;
    this.history = history;
    this.workspace = workspace;
    this.events = events;
    this.clock = clock;
  }

  @Transactional
  public Result move(
      UUID applicationId,
      UUID requestId,
      UUID origin,
      UUID destination,
      String reason,
      CoreCurrentUserProfile staff,
      String authorization) {
    if (!staff.hasCapability("ADMISSIONS_INTAKE_MOVE"))
      throw new AccessDeniedException("Intake movement permission is required.");
    var application = casework.scopedCase(applicationId, staff);
    var actor = staff.user().id();
    var previous = movements.findByApplicationIdAndRequestId(applicationId, requestId);
    if (previous.isPresent()) {
      var movement = previous.get();
      if (!movement.matches(origin, destination, actor, reason))
        throw new IllegalStateException("This request identifier belongs to another move.");
      return result(applicationId, movement);
    }
    if (!origin.equals(application.getIntakeId()) || origin.equals(destination))
      throw new IllegalStateException("Refresh the case and choose a different intake.");
    var originalStatus = application.getStatus();
    if (!ApplicationIntakeMovement.permits(originalStatus))
      throw new IllegalStateException(
          "Only an undecided or accepted, unregistered application can move.");
    if (application.getWithdrawalRequestedAt() != null)
      throw new IllegalStateException(
          "Resolve the applicant’s withdrawal request before moving the case.");
    var caseOffers = offers.lockForApplicationWithdrawal(applicationId);
    if (caseOffers.stream().anyMatch(offer -> offer.getConversionRequestedAt() != null)
        || !Boolean.FALSE.equals(registry.governsApplication(applicationId)))
      throw new IllegalStateException("Registry must decide a change to this enrolment.");
    var target = admissions.moveDestination(application, destination, authorization);
    if (application.isPaymentRequired()
        || target.fee().getPolicyStatus() != ApplicationFeePolicySnapshot.PolicyStatus.FEE_FREE
        || application.getApplicationFeePolicySnapshot().getPolicyStatus()
            != ApplicationFeePolicySnapshot.PolicyStatus.FEE_FREE)
      throw new IllegalStateException(
          "Finance must confirm the disposition of this fee before the case can move.");
    var now = clock.instant();
    var movement =
        movements.saveAndFlush(
            new ApplicationIntakeMovement(
                applicationId,
                requestId,
                origin,
                destination,
                originalStatus,
                application.getVersion(),
                actor,
                reason,
                now,
                "FEE_FREE",
                null));
    casework.retirePriorOutcome(applicationId, caseOffers, actor, reason, now);
    admissions.applyMoveDestination(application, movement, target, actor);
    workspace.reopenQualificationsForApplicantCorrection(applicationId);
    history.save(
        new ApplicationStatusEvent(
            application, originalStatus, ApplicationStatus.DRAFT, movement.reason(), actor));
    events.enqueueIntakeMoveNotification(application, movement.getId());
    return result(applicationId, movement);
  }

  private Result result(UUID applicationId, ApplicationIntakeMovement movement) {
    return new Result(
        applicationId,
        movement.getId(),
        movement.destination(),
        movement.feeDisposition(),
        movement.movedAt());
  }
}
