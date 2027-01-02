package zw.ac.uz.emhare.documentsreporting.document;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.net.URI;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;
import software.amazon.awssdk.services.s3.presigner.model.PresignedGetObjectRequest;
import zw.ac.uz.emhare.documentsreporting.document.api.controller.OfficialDocumentController;
import zw.ac.uz.emhare.documentsreporting.document.infrastructure.persistence.GeneratedDocumentRepository;
import zw.ac.uz.emhare.documentsreporting.document.infrastructure.persistence.model.GeneratedDocument;
import zw.ac.uz.emhare.documentsreporting.infrastructure.persistence.projection.model.OfferLetterProjection;
import zw.ac.uz.emhare.documentsreporting.infrastructure.persistence.projection.model.ProgressionDecisionProjection;
import zw.ac.uz.emhare.documentsreporting.integration.CoreIdentityClient;

/**
 * @author Tinashe K
 */
class OfficialDocumentServiceTest {

  @Test
  void personalDownloadsRequireTheMatchingPortalBeforeOwnershipChecks() throws Exception {
    var scope = zw.ac.uz.emhare.common.security.permission.SelfServiceEndpoint.class;
    var controller = OfficialDocumentController.class;
    var arguments =
        new Class<?>[] {
          org.springframework.security.core.Authentication.class, UUID.class, String.class
        };
    assertEquals(
        "STUDENT", controller.getMethod("studentDownload", arguments).getAnnotation(scope).value());
    assertEquals(
        "ADMISSIONS",
        controller.getMethod("applicantDownload", arguments).getAnnotation(scope).value());
  }

  @Test
  void offerLetterAppearsInOfficialDocumentRegisterWithoutAProgressionDecision() {
    GeneratedDocumentRepository repository = mock(GeneratedDocumentRepository.class);
    GeneratedDocument document = mock(GeneratedDocument.class);
    OfferLetterProjection offerLetter = mock(OfferLetterProjection.class);
    UUID documentId = UUID.randomUUID();

    when(document.getId()).thenReturn(documentId);
    when(document.getDocumentNumber()).thenReturn("OFFER-OFR-2027-0001");
    when(document.getDocumentType()).thenReturn(GeneratedDocument.DocumentType.OFFER_LETTER);
    when(document.getOfferLetter()).thenReturn(offerLetter);
    when(document.getStatus()).thenReturn(GeneratedDocument.Status.REQUESTED);
    when(document.getTemplateCode()).thenReturn("OFFICIAL-OFFER-LETTER");
    when(document.getTemplateVersion()).thenReturn(1);
    when(document.getRequestedAt()).thenReturn(Instant.parse("2027-01-12T08:00:00Z"));
    when(offerLetter.getApplicationNumber()).thenReturn("APP-2027-0001");
    when(offerLetter.getOfferType()).thenReturn("FIRM");
    when(offerLetter.getProgrammeName())
        .thenReturn("Bachelor of Science Honours in Computer Science");

    OfficialDocumentService service =
        new OfficialDocumentService(
            repository,
            mock(S3Presigner.class),
            new DocumentsStorageProperties(
                null, null, null, null, "documents", true, 300, 10_000_000),
            Clock.systemUTC());

    var summary = service.summary(document);

    assertEquals(documentId, summary.id());
    assertEquals("APP-2027-0001", summary.studentNumber());
    assertEquals("FIRM", summary.decisionCode());
    assertEquals("Bachelor of Science Honours in Computer Science", summary.decisionLabel());
  }

  @Test
  void staffOfferLetterDownloadSupportsInlinePreviewAndAttachmentDisposition() throws Exception {
    GeneratedDocumentRepository repository = mock(GeneratedDocumentRepository.class);
    S3Presigner presigner = mock(S3Presigner.class);
    PresignedGetObjectRequest presignedRequest = mock(PresignedGetObjectRequest.class);
    GeneratedDocument document = mock(GeneratedDocument.class);
    UUID documentId = UUID.randomUUID();

    when(repository.findByIdAndDeletedAtIsNull(documentId)).thenReturn(Optional.of(document));
    when(document.getStatus()).thenReturn(GeneratedDocument.Status.STORED);
    when(document.getStorageBucket()).thenReturn("documents");
    when(document.getStorageKey()).thenReturn("offers/OFR-2027-0001-v1.pdf");
    when(document.getDocumentNumber()).thenReturn("OFR-2027-0001-V1");
    when(document.getContentType()).thenReturn("application/pdf");
    when(document.getChecksumSha256()).thenReturn("offer-letter-checksum");
    when(presignedRequest.url())
        .thenReturn(URI.create("http://localhost:9000/documents/OFR-2027-0001-V1.pdf").toURL());
    when(presigner.presignGetObject(any(GetObjectPresignRequest.class)))
        .thenReturn(presignedRequest);

    OfficialDocumentService service =
        new OfficialDocumentService(
            repository,
            presigner,
            new DocumentsStorageProperties(
                null, null, null, null, "documents", true, 300, 10_000_000),
            Clock.systemUTC());

    service.download(documentId, "inline");
    service.download(documentId, "attachment");

    ArgumentCaptor<GetObjectPresignRequest> requestCaptor =
        ArgumentCaptor.forClass(GetObjectPresignRequest.class);
    verify(presigner, times(2)).presignGetObject(requestCaptor.capture());
    assertEquals(
        "inline; filename=\"OFR-2027-0001-V1.pdf\"",
        requestCaptor.getAllValues().get(0).getObjectRequest().responseContentDisposition());
    assertEquals(
        "attachment; filename=\"OFR-2027-0001-V1.pdf\"",
        requestCaptor.getAllValues().get(1).getObjectRequest().responseContentDisposition());
    assertThrows(IllegalArgumentException.class, () -> service.download(documentId, "unsupported"));
  }

  @Test
  void applicantCannotOpenEvenTheirCurrentPublishedOfferLetter() throws Exception {
    var documentRepository = mock(GeneratedDocumentRepository.class);
    var presigner = mock(S3Presigner.class);
    var document = mock(GeneratedDocument.class);
    var documentId = UUID.randomUUID();
    var applicantUserId = UUID.randomUUID();
    when(documentRepository.findByIdAndDeletedAtIsNull(documentId))
        .thenReturn(Optional.of(document));
    when(document.getDocumentType()).thenReturn(GeneratedDocument.DocumentType.OFFER_LETTER);
    when(document.getOwnerUserId()).thenReturn(applicantUserId);
    when(document.getStatus()).thenReturn(GeneratedDocument.Status.STORED);
    var service = service(documentRepository, presigner, 300);
    var identity = mock(CoreIdentityClient.class);
    var caller = mock(org.springframework.security.core.Authentication.class);
    var user =
        new CoreIdentityClient.CoreUserSummary(
            applicantUserId,
            UUID.randomUUID(),
            "applicant",
            "applicant@example.test",
            "Applicant",
            "ACTIVE");
    when(identity.syncCurrentUser(caller))
        .thenReturn(
            new CoreIdentityClient.CoreCurrentUserProfile(user, java.util.List.of(), null, false));
    var controller = new OfficialDocumentController(null, service, identity, null);
    for (String disposition : java.util.List.of("inline", "attachment")) {
      assertThrows(
          org.springframework.security.access.AccessDeniedException.class,
          () -> controller.applicantDownload(caller, documentId, disposition));
    }
    org.mockito.Mockito.verifyNoInteractions(presigner);
    assertThrows(
        org.springframework.security.access.AccessDeniedException.class,
        () -> service.applicantReceiptDownload(documentId, UUID.randomUUID(), "inline"));
  }

  @Test
  void applicantCanDownloadTheirStoredFeeReceiptOnly() throws Exception {
    var repository = mock(GeneratedDocumentRepository.class);
    var presigner = mock(S3Presigner.class);
    var signed = mock(PresignedGetObjectRequest.class);
    var owner = UUID.randomUUID();
    var documentId = UUID.randomUUID();
    var now = java.time.Instant.now();
    var receipt =
        new zw.ac.uz.emhare.common.messaging.ApplicationFeeReceiptRequested(
            UUID.randomUUID(),
            1,
            now,
            UUID.randomUUID(),
            owner,
            "RCT-19",
            "PAY-19",
            "BANK",
            "STMT-19",
            java.math.BigDecimal.TEN,
            "USD",
            now);
    var document = new GeneratedDocument(receipt, now);
    org.springframework.test.util.ReflectionTestUtils.setField(document, "id", documentId);
    when(repository.findByIdAndDeletedAtIsNull(documentId)).thenReturn(Optional.of(document));
    var service = service(repository, presigner, 300);
    assertThrows(
        IllegalStateException.class,
        () -> service.applicantReceiptDownload(documentId, owner, "attachment"));
    document.beginGeneration(now);
    document.markStored("documents", document.storageKey(), "version", "sha", 100, 1, now);
    assertThrows(
        org.springframework.security.access.AccessDeniedException.class,
        () -> service.applicantReceiptDownload(documentId, null, "attachment"));
    assertThrows(
        org.springframework.security.access.AccessDeniedException.class,
        () -> service.applicantReceiptDownload(documentId, UUID.randomUUID(), "attachment"));
    when(signed.url()).thenReturn(URI.create("https://storage.example.test/receipt").toURL());
    when(presigner.presignGetObject(any(GetObjectPresignRequest.class))).thenReturn(signed);
    assertEquals(
        documentId, service.applicantReceiptDownload(documentId, owner, "attachment").documentId());
  }

  @Test
  void ownerBoundDownloadsFailClosedAcrossCardReportAndOfferPaths() {
    GeneratedDocumentRepository documents = mock(GeneratedDocumentRepository.class);
    GeneratedDocument card = mock(GeneratedDocument.class);
    UUID cardId = UUID.randomUUID();
    UUID owner = UUID.randomUUID();
    when(documents.findByIdAndDeletedAtIsNull(cardId)).thenReturn(Optional.of(card));
    when(card.getDocumentType()).thenReturn(GeneratedDocument.DocumentType.STUDENT_ID_CARD);
    when(card.getOwnerUserId()).thenReturn(owner);
    OfficialDocumentService service = service(documents, mock(S3Presigner.class), 300);

    assertThrows(
        org.springframework.security.access.AccessDeniedException.class,
        () -> service.studentIdentityCardDownload(cardId, null, "inline"));
    assertThrows(
        org.springframework.security.access.AccessDeniedException.class,
        () -> service.studentIdentityCardDownload(cardId, UUID.randomUUID(), "inline"));
    when(card.getDocumentType()).thenReturn(GeneratedDocument.DocumentType.OFFER_LETTER);
    assertThrows(
        org.springframework.security.access.AccessDeniedException.class,
        () -> service.studentIdentityCardDownload(cardId, owner, "inline"));
    assertThrows(
        org.springframework.security.access.AccessDeniedException.class,
        () -> service.registrationReportDownload(cardId, owner, "inline"));
    assertThrows(
        org.springframework.security.access.AccessDeniedException.class,
        () -> service.applicantReceiptDownload(cardId, owner, "inline"));
  }

  @Test
  void downloadRejectsMissingOrUnstoredDocumentsAndClampsUrlValidity() throws Exception {
    GeneratedDocumentRepository documents = mock(GeneratedDocumentRepository.class);
    S3Presigner presigner = mock(S3Presigner.class);
    UUID missingId = UUID.randomUUID();
    when(documents.findByIdAndDeletedAtIsNull(missingId)).thenReturn(Optional.empty());
    OfficialDocumentService service = service(documents, presigner, 10);
    assertThrows(IllegalArgumentException.class, () -> service.download(missingId, "inline"));

    GeneratedDocument requested = mock(GeneratedDocument.class);
    UUID requestedId = UUID.randomUUID();
    when(documents.findByIdAndDeletedAtIsNull(requestedId)).thenReturn(Optional.of(requested));
    when(requested.getStatus()).thenReturn(GeneratedDocument.Status.REQUESTED);
    assertThrows(IllegalStateException.class, () -> service.download(requestedId, "inline"));
    verify(presigner, never()).presignGetObject(any(GetObjectPresignRequest.class));
  }

  @Test
  void registerSummariesCoverCardReportDecisionAndRetrySemantics() {
    GeneratedDocumentRepository documents = mock(GeneratedDocumentRepository.class);
    GeneratedDocument card = summaryDocument(GeneratedDocument.DocumentType.STUDENT_ID_CARD);
    GeneratedDocument report = summaryDocument(GeneratedDocument.DocumentType.REGISTRATION_REPORT);
    GeneratedDocument result = summaryDocument(GeneratedDocument.DocumentType.RESULT_SLIP);
    ProgressionDecisionProjection decision = mock(ProgressionDecisionProjection.class);
    when(result.getProgressionDecision()).thenReturn(decision);
    when(decision.getDecisionCode()).thenReturn("PROCEED");
    when(decision.getDecisionLabel()).thenReturn("Proceed");
    when(report.getRegistrationReportOutputFormat())
        .thenReturn(GeneratedDocument.RegistrationReportOutputFormat.CSV);
    when(report.getRegistrationReportType())
        .thenReturn(GeneratedDocument.RegistrationReportType.CLASS_LIST);
    when(documents.saveAndFlush(any())).thenAnswer(invocation -> invocation.getArgument(0));
    OfficialDocumentService service = service(documents, mock(S3Presigner.class), 5000);

    var summaries = List.of(card, report, result).stream().map(service::summary).toList();

    assertEquals("BSC", summaries.get(0).decisionCode());
    assertEquals("CSV", summaries.get(1).decisionCode());
    assertEquals("PROCEED", summaries.get(2).decisionCode());
    UUID failedId = UUID.randomUUID();
    GeneratedDocument failed = summaryDocument(GeneratedDocument.DocumentType.STUDENT_ID_CARD);
    when(documents.findByIdAndDeletedAtIsNull(failedId)).thenReturn(Optional.of(failed));
    service.retry(failedId, 0);
    verify(failed).requestRetry(any(Long.class), any(Instant.class));
  }

  private GeneratedDocument summaryDocument(GeneratedDocument.DocumentType type) {
    GeneratedDocument document = mock(GeneratedDocument.class);
    when(document.getId()).thenReturn(UUID.randomUUID());
    when(document.getDocumentNumber()).thenReturn("DOC-1");
    when(document.getDocumentType()).thenReturn(type);
    when(document.getStatus()).thenReturn(GeneratedDocument.Status.REQUESTED);
    when(document.getTemplateCode()).thenReturn("TEMPLATE");
    when(document.getRequestedAt()).thenReturn(Instant.parse("2026-09-02T10:00:00Z"));
    when(document.getStudentNumber()).thenReturn("R260001");
    when(document.getProgrammeCode()).thenReturn("BSC");
    when(document.getProgrammeName()).thenReturn("Science");
    when(document.canRetry()).thenReturn(true);
    return document;
  }

  private OfficialDocumentService service(
      GeneratedDocumentRepository documents, S3Presigner presigner, long validitySeconds) {
    return new OfficialDocumentService(
        documents,
        presigner,
        new DocumentsStorageProperties(
            null, null, null, null, "documents", true, validitySeconds, 10_000_000),
        Clock.fixed(Instant.parse("2026-09-02T10:00:00Z"), java.time.ZoneOffset.UTC));
  }
}
