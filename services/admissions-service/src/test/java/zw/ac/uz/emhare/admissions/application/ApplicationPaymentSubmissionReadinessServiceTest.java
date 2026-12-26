package zw.ac.uz.emhare.admissions.application;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import zw.ac.uz.emhare.admissions.domain.model.Application;
import zw.ac.uz.emhare.admissions.domain.model.ApplicationPaymentReference;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ApplicationPaymentReferenceRepository;
import zw.ac.uz.emhare.admissions.integration.DocumentsReportingClient;
import zw.ac.uz.emhare.admissions.integration.DocumentsReportingClient.UploadedDocumentSnapshot;

/**
 * @author Tinashe K
 */
@ExtendWith(MockitoExtension.class)
class ApplicationPaymentSubmissionReadinessServiceTest {

  @Mock private ApplicationPaymentReferenceRepository paymentReferenceRepository;
  @Mock private DocumentsReportingClient documentsReportingClient;

  @InjectMocks private ApplicationPaymentSubmissionReadinessService service;

  private final UUID applicationId = UUID.randomUUID();
  private final UUID financePaymentReferenceId = UUID.randomUUID();

  @ParameterizedTest
  @ValueSource(strings = {"PENDING", "VERIFIED"})
  void uploadedProofAllowsSubmissionWhileFinanceClearanceIsPending(String verificationStatus) {
    var readiness = evaluateWithDocuments(paymentProof(verificationStatus));

    assertTrue(readiness.readyForSubmission());
    assertFalse(readiness.clearedForReview());
    assertTrue(readiness.summary().contains("pending"));
  }

  @Test
  void rejectedProofDoesNotBlockAReplacementAwaitingVerification() {
    var readiness = evaluateWithDocuments(paymentProof("REJECTED"), paymentProof("PENDING"));

    assertTrue(readiness.readyForSubmission());
    assertFalse(readiness.clearedForReview());
  }

  @Test
  void pendingPaymentWithoutProofDoesNotAllowSubmission() {
    assertFalse(evaluateWithDocuments().readyForSubmission());
  }

  @ParameterizedTest
  @ValueSource(strings = {"REJECTED", "UNKNOWN"})
  void unusablePaymentProofDoesNotAllowSubmission(String verificationStatus) {
    var readiness = evaluateWithDocuments(paymentProof(verificationStatus));

    assertFalse(readiness.readyForSubmission());
    assertFalse(readiness.clearedForReview());
  }

  @Test
  void unrelatedDocumentsDoNotAllowSubmission() {
    var readiness =
        evaluateWithDocuments(
            document("APPLICATION", financePaymentReferenceId, "PROOF_OF_PAYMENT", "PENDING"),
            document("FINANCE_RECORD", UUID.randomUUID(), "PROOF_OF_PAYMENT", "PENDING"),
            document("FINANCE_RECORD", financePaymentReferenceId, "RECEIPT", "PENDING"));

    assertFalse(readiness.readyForSubmission());
  }

  private ApplicationPaymentSubmissionReadinessService.PaymentSubmissionReadiness
      evaluateWithDocuments(UploadedDocumentSnapshot... documents) {
    Application application = pendingPaymentApplication(applicationId);
    ApplicationPaymentReference paymentReference = mock(ApplicationPaymentReference.class);
    when(paymentReference.getFinancePaymentReferenceId()).thenReturn(financePaymentReferenceId);
    when(paymentReferenceRepository.findByApplicationIdAndDeletedAtIsNull(applicationId))
        .thenReturn(Optional.of(paymentReference));
    when(documentsReportingClient.paymentProofs(financePaymentReferenceId))
        .thenReturn(List.of(documents));

    return service.evaluate(application);
  }

  private Application pendingPaymentApplication(UUID applicationId) {
    Application application = mock(Application.class);
    when(application.getId()).thenReturn(applicationId);
    when(application.isPaymentRequired()).thenReturn(true);
    when(application.canEnterReview()).thenReturn(false);
    return application;
  }

  private UploadedDocumentSnapshot paymentProof(String verificationStatus) {
    return document(
        "FINANCE_RECORD", financePaymentReferenceId, "PROOF_OF_PAYMENT", verificationStatus);
  }

  private UploadedDocumentSnapshot document(
      String ownerType, UUID ownerId, String documentType, String verificationStatus) {
    return new UploadedDocumentSnapshot(
        UUID.randomUUID(),
        ownerType,
        ownerId,
        documentType,
        "payment.pdf",
        "application/pdf",
        1200L,
        "checksum",
        UUID.randomUUID(),
        Instant.parse("2026-08-10T07:00:00Z"),
        verificationStatus,
        null,
        null,
        null,
        verificationStatus.equals("REJECTED") ? "Unreadable receipt" : null,
        null,
        null,
        0L);
  }
}
