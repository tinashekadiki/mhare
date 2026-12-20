package zw.ac.uz.emhare.admissions.application;

import java.time.*;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import zw.ac.uz.emhare.admissions.domain.model.*;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.*;
import zw.ac.uz.emhare.admissions.integration.AdmissionsIntegrationOutboxService;
import zw.ac.uz.emhare.admissions.integration.http.*;
import zw.ac.uz.emhare.common.admissions.AdmissionCorrectionEvidence;

/**
 * Confirms each service's recorded outcome while retaining the original converted case. @author
 * Tinashe K
 */
@Service
public class AdmissionCorrectionHandoffService {
  private final AdmissionDecisionCorrectionRepository corrections;
  private final ApplicationRepository applications;
  private final AdmissionOfferRepository offers;
  private final StudentRecordsReportingHttpService registry;
  private final FinanceHttpService finance;
  private final AdmissionsIntegrationOutboxService notifications;
  private final AdmissionCorrectionRegister register;
  private final Clock clock;

  public AdmissionCorrectionHandoffService(
      AdmissionDecisionCorrectionRepository corrections,
      ApplicationRepository applications,
      AdmissionOfferRepository offers,
      StudentRecordsReportingHttpService registry,
      FinanceHttpService finance,
      AdmissionsIntegrationOutboxService notifications,
      Clock clock,
      AdmissionCorrectionRegister register) {
    this.register = register;
    this.corrections = corrections;
    this.applications = applications;
    this.offers = offers;
    this.registry = registry;
    this.finance = finance;
    this.notifications = notifications;
    this.clock = clock;
  }

  public AdmissionCorrectionRegister.Queue pending(
      boolean registry, int page, int size, Map<String, String> parameters) {
    return register.pending(
        registry ? "AWAITING_REGISTRY" : "AWAITING_FINANCE", page, size, parameters);
  }

  @Transactional
  public String confirm(
      UUID id, boolean registryOwner, String action, UUID recordId, String reason, UUID actor) {
    var row =
        corrections
            .lockForHandoff(id)
            .orElseThrow(() -> new IllegalArgumentException("Correction not found."));
    var prior = row.acknowledgement(registryOwner);
    if (prior != null) {
      if (prior.actor().equals(actor)
          && prior.reason().equals(reason.strip())
          && prior.action().equals(action)
          && Objects.equals(prior.recordId(), recordId)) return row.state();
      throw new IllegalStateException("A different outcome has already been recorded.");
    }
    if (!(registryOwner ? "AWAITING_REGISTRY" : "AWAITING_FINANCE").equals(row.state()))
      throw new IllegalStateException("This correction is outside the current review stage.");
    var application = applications.findById(row.applicationId()).orElseThrow();
    UUID offerId = row.confirmedOfferId(), studentId = row.confirmedStudentId();
    if (registryOwner) {
      var candidates =
          offers.lockForApplicationWithdrawal(row.applicationId()).stream()
              .filter(
                  o ->
                      o.getConversionRequestedAt() != null
                          || o.getStatus() == OfferStatus.CONVERTED)
              .toList();
      if (candidates.size() != 1)
        throw new IllegalStateException(
            "Reconcile the original conversion and offer before confirming the Registry outcome.");
      offerId = candidates.getFirst().getId();
      studentId = candidates.getFirst().getConvertedStudentId();
    }
    var request =
        new AdmissionCorrectionEvidence(
            row.applicationId(), offerId, studentId, action, recordId, row.requestedAt());
    var proof =
        registryOwner
            ? registry.verifyAdmissionCorrection(request)
            : finance.verifyAdmissionCorrection(request);
    if (proof == null
        || proof.studentId() == null
        || (studentId != null && !studentId.equals(proof.studentId()))
        || !request.verified(proof.studentId()).equals(proof))
      throw new IllegalStateException("The owning service did not confirm matching evidence.");
    if (registryOwner)
      row.acknowledgeRegistry(
          offerId, proof.studentId(), action, recordId, reason, actor, clock.instant());
    else {
      row.acknowledgeFinance(action, recordId, reason, actor, clock.instant());
      notifications.enqueueCorrectionReconciledNotification(application, row.getId());
    }
    corrections.saveAndFlush(row);
    return row.state();
  }
}
