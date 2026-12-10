package zw.ac.uz.emhare.admissions.application;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.time.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.*;
import org.springframework.security.access.AccessDeniedException;
import zw.ac.uz.emhare.admissions.domain.model.*;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.*;
import zw.ac.uz.emhare.admissions.integration.*;
import zw.ac.uz.emhare.admissions.integration.CoreIdentityClient.*;
import zw.ac.uz.emhare.admissions.integration.http.RegistryOwnershipHttpService;

/**
 * Intake transitions respect Registry ownership, pending withdrawal and both fee policies. @author
 * Tinashe K
 */
class IntakeMovementAccessTest {
  private final UUID caseId = UUID.randomUUID(),
      requestId = UUID.randomUUID(),
      origin = UUID.randomUUID(),
      destination = UUID.randomUUID(),
      actor = UUID.randomUUID();
  private final String reason = "Approved change of intake", bearer = "Bearer test";
  private final Instant now = Instant.parse("2027-02-10T00:00:00Z");
  private final ApplicationIntakeMovementRepository movements = mock();
  private final AdmissionDecisionCorrectionService casework = mock();
  private final AdmissionOfferRepository offers = mock();
  private final AdmissionsApplicationService admissions = mock();
  private final RegistryOwnershipHttpService registry = mock();
  private final AdmissionsIntegrationOutboxService events = mock();
  private final ApplicationIntakeMovementService service =
      new ApplicationIntakeMovementService(
          movements,
          casework,
          offers,
          admissions,
          registry,
          mock(),
          mock(),
          events,
          Clock.fixed(now, ZoneOffset.UTC));
  private final CoreCurrentUserProfile staff =
      new CoreCurrentUserProfile(
          new CoreUserSummary(actor, null, "officer", null, "Officer", "ACTIVE"),
          List.of(),
          List.of(),
          List.of("ADMISSIONS_INTAKE_MOVE"),
          true);
  private final Application application = mock();
  private final ApplicationFeePolicySnapshot free =
      ApplicationFeePolicySnapshot.feeFree("Institutional waiver for this route", actor, now);
  private final AdmissionsApplicationService.MoveDestination target =
      new AdmissionsApplicationService.MoveDestination(null, List.of(), free);

  @BeforeEach
  void acceptedCase() {
    when(casework.scopedCase(caseId, staff)).thenReturn(application);
    when(application.getStatus()).thenReturn(ApplicationStatus.ACCEPTED);
    when(application.getIntakeId()).thenReturn(origin);
    when(application.getApplicationFeePolicySnapshot()).thenReturn(free);
    when(registry.governsApplication(caseId)).thenReturn(false);
    when(admissions.moveDestination(application, destination, bearer)).thenReturn(target);
    when(movements.saveAndFlush(any())).thenAnswer(call -> call.getArgument(0));
  }

  private ApplicationIntakeMovementService.Result move() {
    return service.move(caseId, requestId, origin, destination, reason, staff, bearer);
  }

  @Test
  void onlyAssignedStaffCanMoveACurrentUnwithdrawnCase() {
    assertThatThrownBy(
            () ->
                service.move(
                    caseId,
                    requestId,
                    origin,
                    destination,
                    reason,
                    new CoreCurrentUserProfile(staff.user(), List.of()),
                    bearer))
        .isInstanceOf(AccessDeniedException.class);
    assertThatThrownBy(() -> service.move(caseId, requestId, origin, origin, reason, staff, bearer))
        .hasMessageContaining("different intake");
    when(application.getIntakeId()).thenReturn(UUID.randomUUID());
    assertThatThrownBy(this::move).hasMessageContaining("Refresh");
    when(application.getIntakeId()).thenReturn(origin);
    when(application.getStatus()).thenReturn(ApplicationStatus.CONVERTED);
    assertThatThrownBy(this::move).hasMessageContaining("unregistered");
    when(application.getStatus()).thenReturn(ApplicationStatus.SUBMITTED);
    when(application.getWithdrawalRequestedAt()).thenReturn(now);
    assertThatThrownBy(this::move).hasMessageContaining("withdrawal");
    verifyNoInteractions(events);
  }

  @Test
  void acceptedApplicantMovesOnceAndTheOriginalRequestCanBeRetried() {
    var result = move();
    assertThat(result.destination()).isEqualTo(destination);
    assertThat(result.feeDisposition()).isEqualTo("FEE_FREE");
    var captured = org.mockito.ArgumentCaptor.forClass(ApplicationIntakeMovement.class);
    verify(movements).saveAndFlush(captured.capture());
    when(movements.findByApplicationIdAndRequestId(caseId, requestId))
        .thenReturn(Optional.of(captured.getValue()));
    assertThat(move()).isEqualTo(result);
    assertThatThrownBy(
            () -> service.move(caseId, requestId, origin, UUID.randomUUID(), reason, staff, bearer))
        .hasMessageContaining("another move");
    verify(events).enqueueIntakeMoveNotification(application, result.movementId());
    verify(admissions).applyMoveDestination(application, captured.getValue(), target, actor);
  }

  @Test
  void incompleteOrUnrelatedRegistryChecksCannotReleaseAnAcceptedOffer() {
    var converted = mock(AdmissionOffer.class);
    when(converted.getConversionRequestedAt()).thenReturn(now);
    when(offers.lockForApplicationWithdrawal(caseId)).thenReturn(List.of(converted));
    assertThatThrownBy(this::move).hasMessageContaining("Registry");
    verify(registry, never()).governsApplication(caseId);
    when(converted.getConversionRequestedAt()).thenReturn(null);
    for (Boolean held : Arrays.asList(true, null)) {
      when(registry.governsApplication(caseId)).thenReturn(held);
      assertThatThrownBy(this::move).hasMessageContaining("Registry");
    }
    verifyNoInteractions(events);
  }

  @ParameterizedTest
  @ValueSource(strings = {"origin-payment", "origin-unknown", "destination-unknown"})
  void financialEvidenceIsRequiredBeforeChangingIntakes(String obligation) {
    if (obligation.equals("origin-payment")) when(application.isPaymentRequired()).thenReturn(true);
    if (obligation.equals("origin-unknown"))
      when(application.getApplicationFeePolicySnapshot())
          .thenReturn(ApplicationFeePolicySnapshot.legacyUnsnapshotted());
    if (obligation.equals("destination-unknown"))
      when(admissions.moveDestination(application, destination, bearer))
          .thenReturn(
              new AdmissionsApplicationService.MoveDestination(
                  null, List.of(), ApplicationFeePolicySnapshot.legacyUnsnapshotted()));
    assertThatThrownBy(this::move).hasMessageContaining("Finance");
    verify(movements, never()).saveAndFlush(any());
    verifyNoInteractions(events);
  }
}
