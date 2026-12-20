package zw.ac.uz.emhare.admissions.application;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import zw.ac.uz.emhare.admissions.domain.model.*;
import zw.ac.uz.emhare.common.admissions.AdmissionCorrectionEvidence;

/**
 * @author Tinashe K
 */
class AdmissionCorrectionHandoffTest {
  @Test
  void bothOwningServicesConfirmInOrderAndCannotOverwriteAnEarlierDecision() {
    var maker = UUID.randomUUID();
    var checker = UUID.randomUUID();
    var student = UUID.randomUUID();
    var offer = UUID.randomUUID();
    var now = Instant.now();
    var row =
        new AdmissionDecisionCorrection(
            UUID.randomUUID(),
            UUID.randomUUID(),
            ApplicationStatus.CONVERTED,
            8,
            "Incorrect admission recorded",
            maker,
            now);
    row.decide(true, "Checked original decision", checker, now, true);
    assertThatThrownBy(
            () ->
                row.acknowledgeFinance(
                    "NO_CHANGE", null, "Confirmed existing Finance position", checker, now))
        .isInstanceOf(IllegalStateException.class);
    row.acknowledgeRegistry(
        offer, student, "NO_CHANGE", null, "Registry retained the existing enrolment", maker, now);
    assertThat(row.state()).isEqualTo("AWAITING_FINANCE");
    assertThat(row.confirmedStudentId()).isEqualTo(student);
    assertThatThrownBy(
            () ->
                row.acknowledgeRegistry(
                    offer, student, "NO_CHANGE", null, "Another decision already made", maker, now))
        .isInstanceOf(IllegalStateException.class);
    row.acknowledgeFinance("NO_CHANGE", null, "Confirmed existing Finance position", checker, now);
    assertThat(row.state()).isEqualTo("RECONCILED");
    assertThat(row.originalStatus()).isEqualTo(ApplicationStatus.CONVERTED);
  }

  @Test
  void crossServiceProofMustMatchOriginalOfferAndStudentAndRetriesNotifyOnlyOnce() {
    var corrections =
        mock(
            zw.ac.uz.emhare.admissions.infrastructure.persistence
                .AdmissionDecisionCorrectionRepository.class);
    var apps =
        mock(zw.ac.uz.emhare.admissions.infrastructure.persistence.ApplicationRepository.class);
    var offers =
        mock(zw.ac.uz.emhare.admissions.infrastructure.persistence.AdmissionOfferRepository.class);
    var registry =
        mock(zw.ac.uz.emhare.admissions.integration.http.StudentRecordsReportingHttpService.class);
    var finance = mock(zw.ac.uz.emhare.admissions.integration.http.FinanceHttpService.class);
    var notifications =
        mock(zw.ac.uz.emhare.admissions.integration.AdmissionsIntegrationOutboxService.class);
    var register =
        mock(
            zw.ac.uz.emhare.admissions.infrastructure.persistence.AdmissionCorrectionRegister
                .class);
    var service =
        new AdmissionCorrectionHandoffService(
            corrections,
            apps,
            offers,
            registry,
            finance,
            notifications,
            java.time.Clock.systemUTC(),
            register);
    var caseId = UUID.randomUUID();
    var id = UUID.randomUUID();
    var actor = UUID.randomUUID();
    var student = UUID.randomUUID();
    var now = Instant.now();
    var offer = mock(AdmissionOffer.class);
    var app = mock(Application.class);
    var row =
        new AdmissionDecisionCorrection(
            caseId,
            UUID.randomUUID(),
            ApplicationStatus.CONVERTED,
            3,
            "Wrong outcome recorded",
            UUID.randomUUID(),
            now);
    assertThatThrownBy(
            () -> service.confirm(id, true, "NO_CHANGE", null, "Read the original file", actor))
        .hasMessageContaining("not found");
    var params = java.util.Map.of("sort", "applicationNumber");
    service.pending(true, 1, 25, params);
    verify(register).pending("AWAITING_REGISTRY", 1, 25, params);
    service.pending(false, 0, 50, params);
    verify(register).pending("AWAITING_FINANCE", 0, 50, params);
    row.decide(true, "Confirmed original error", actor, now, true);
    when(corrections.lockForHandoff(id)).thenReturn(java.util.Optional.of(row));
    when(apps.findById(caseId)).thenReturn(java.util.Optional.of(app));
    assertThatThrownBy(
            () -> service.confirm(id, false, "NO_CHANGE", null, "Finance examined the case", actor))
        .hasMessageContaining("current review stage");
    assertThatThrownBy(
            () -> service.confirm(id, true, "NO_CHANGE", null, "Registry examined the case", actor))
        .hasMessageContaining("original conversion");
    var unconverted = mock(AdmissionOffer.class);
    when(unconverted.getStatus()).thenReturn(OfferStatus.ACCEPTED);
    when(offers.lockForApplicationWithdrawal(caseId)).thenReturn(List.of(unconverted));
    assertThatThrownBy(
            () -> service.confirm(id, true, "NO_CHANGE", null, "Registry examined the case", actor))
        .hasMessageContaining("original conversion");
    var offerId = UUID.randomUUID();
    when(offer.getId()).thenReturn(offerId);
    when(offer.getStatus()).thenReturn(OfferStatus.CONVERTED);
    when(offer.getConvertedStudentId()).thenReturn(student);
    when(offers.lockForApplicationWithdrawal(caseId)).thenReturn(java.util.List.of(offer));
    var request =
        new zw.ac.uz.emhare.common.admissions.AdmissionCorrectionEvidence(
            caseId, offerId, student, "NO_CHANGE", null, now);
    for (var mismatch :
        java.util.Arrays.asList(
            null,
            new AdmissionCorrectionEvidence.Verification(caseId, offerId, null, "NO_CHANGE", null),
            new AdmissionCorrectionEvidence.Verification(
                UUID.randomUUID(), offerId, student, "NO_CHANGE", null))) {
      when(registry.verifyAdmissionCorrection(request)).thenReturn(mismatch);
      assertThatThrownBy(
              () ->
                  service.confirm(
                      id, true, "NO_CHANGE", null, "Registry checked previous decision", actor))
          .hasMessageContaining("matching evidence");
    }
    when(registry.verifyAdmissionCorrection(request))
        .thenReturn(request.verified(UUID.randomUUID()), request.verified(student));
    assertThatThrownBy(
            () ->
                service.confirm(
                    id, true, "NO_CHANGE", null, "Registry checked previous decision", actor))
        .isInstanceOf(IllegalStateException.class);
    assertThat(
            service.confirm(
                id, true, "NO_CHANGE", null, "Registry checked previous decision", actor))
        .isEqualTo("AWAITING_FINANCE");
    assertThat(
            service.confirm(
                id, true, "NO_CHANGE", null, "Registry checked previous decision", actor))
        .isEqualTo("AWAITING_FINANCE");
    assertThatThrownBy(
            () ->
                service.confirm(
                    id, true, "NO_CHANGE", null, "A contradictory signed decision", actor))
        .isInstanceOf(IllegalStateException.class);
    assertThatThrownBy(
            () ->
                service.confirm(
                    id,
                    true,
                    "NO_CHANGE",
                    null,
                    "Registry checked previous decision",
                    UUID.randomUUID()))
        .hasMessageContaining("different outcome");
    assertThatThrownBy(
            () ->
                service.confirm(
                    id,
                    true,
                    "REGISTRATION_AMENDMENT",
                    UUID.randomUUID(),
                    "Registry checked previous decision",
                    actor))
        .hasMessageContaining("different outcome");
    assertThatThrownBy(
            () ->
                service.confirm(
                    id,
                    true,
                    "NO_CHANGE",
                    UUID.randomUUID(),
                    "Registry checked previous decision",
                    actor))
        .hasMessageContaining("different outcome");
    when(finance.verifyAdmissionCorrection(request)).thenReturn(request.verified(student));
    assertThat(
            service.confirm(
                id, false, "NO_CHANGE", null, "Finance checked the original records", actor))
        .isEqualTo("RECONCILED");
    assertThat(
            service.confirm(
                id, false, "NO_CHANGE", null, "Finance checked the original records", actor))
        .isEqualTo("RECONCILED");
    verify(notifications).enqueueCorrectionReconciledNotification(app, row.getId());
  }
}
