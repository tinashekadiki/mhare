package zw.ac.uz.emhare.documentsreporting.upload;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.net.URI;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadBucketResponse;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectResponse;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;
import software.amazon.awssdk.services.s3.presigner.model.PresignedGetObjectRequest;
import zw.ac.uz.emhare.common.security.EmhareCurrentUser;
import zw.ac.uz.emhare.common.security.EmhareCurrentUserResolver;
import zw.ac.uz.emhare.documentsreporting.document.DocumentsStorageProperties;
import zw.ac.uz.emhare.documentsreporting.integration.DocumentVerificationOutboxService;
import zw.ac.uz.emhare.documentsreporting.upload.domain.model.UploadedDocument;
import zw.ac.uz.emhare.documentsreporting.upload.infrastructure.persistence.UploadedDocumentRepository;
import zw.ac.uz.emhare.documentsreporting.upload.ocr.DocumentOcrService;

/**
 * @author Tinashe K
 */
class UploadedDocumentServiceTest {

  @AfterEach
  void clearTransactionSynchronization() {
    if (TransactionSynchronizationManager.isSynchronizationActive()) {
      TransactionSynchronizationManager.clearSynchronization();
    }
  }

  @Test
  void uploadInspectsContentAndDeletesTheObjectWhenPersistenceRollsBack() {
    UploadedDocumentRepository repository =
        org.mockito.Mockito.mock(UploadedDocumentRepository.class);
    EmhareCurrentUserResolver userResolver =
        org.mockito.Mockito.mock(EmhareCurrentUserResolver.class);
    S3Client s3Client = org.mockito.Mockito.mock(S3Client.class);
    UUID actorUserId = UUID.randomUUID();
    when(userResolver.requireCurrentUser())
        .thenReturn(
            new EmhareCurrentUser(
                actorUserId,
                actorUserId,
                "applicant@example.test",
                "applicant",
                "Applicant",
                Set.of("applicant")));
    when(s3Client.headBucket(any(java.util.function.Consumer.class)))
        .thenReturn(HeadBucketResponse.builder().build());
    when(s3Client.putObject(any(PutObjectRequest.class), any(RequestBody.class)))
        .thenReturn(PutObjectResponse.builder().versionId("object-version-1").build());
    when(repository.saveAndFlush(any(UploadedDocument.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));
    UploadedDocumentService service = service(repository, userResolver, s3Client, 1_000_000);
    TransactionSynchronizationManager.initSynchronization();
    UUID ownerId = UUID.randomUUID();

    var summary =
        service.upload(
            "APPLICATION",
            ownerId,
            "national id",
            null,
            new MockMultipartFile(
                "file",
                "identity.exe",
                "application/octet-stream",
                "%PDF-1.7\ncontent".getBytes()));

    assertEquals("application/pdf", summary.mimeType());
    assertEquals("NATIONAL_ID", summary.documentTypeCode());
    assertEquals(UploadedDocument.VerificationStatus.PENDING, summary.verificationStatus());
    TransactionSynchronizationManager.getSynchronizations()
        .forEach(
            synchronization ->
                synchronization.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK));
    verify(s3Client).deleteObject(any(DeleteObjectRequest.class));
  }

  @Test
  void uploadRejectsOversizedContentBeforeCallingObjectStorage() {
    UploadedDocumentRepository repository =
        org.mockito.Mockito.mock(UploadedDocumentRepository.class);
    EmhareCurrentUserResolver userResolver =
        org.mockito.Mockito.mock(EmhareCurrentUserResolver.class);
    S3Client s3Client = org.mockito.Mockito.mock(S3Client.class);
    UUID actorUserId = UUID.randomUUID();
    when(userResolver.requireCurrentUser())
        .thenReturn(
            new EmhareCurrentUser(
                actorUserId,
                actorUserId,
                "applicant@example.test",
                "applicant",
                "Applicant",
                Set.of("applicant")));
    UploadedDocumentService service = service(repository, userResolver, s3Client, 4);

    assertThrows(
        IllegalArgumentException.class,
        () ->
            service.upload(
                "APPLICATION",
                UUID.randomUUID(),
                "NATIONAL_ID",
                null,
                new MockMultipartFile(
                    "file", "identity.pdf", "application/pdf", "%PDF-1.7".getBytes())));

    verify(s3Client, never()).putObject(any(PutObjectRequest.class), any(RequestBody.class));
  }

  @Test
  void queuesOcrOnlyAfterTheMalwareScanAndTrustedDocumentPersistence() {
    UploadedDocumentRepository repository = mock(UploadedDocumentRepository.class);
    EmhareCurrentUserResolver userResolver = mock(EmhareCurrentUserResolver.class);
    S3Client s3Client = mock(S3Client.class);
    MalwareScanner malwareScanner = mock(MalwareScanner.class);
    DocumentOcrService documentOcrService = mock(DocumentOcrService.class);
    UUID actorUserId = UUID.randomUUID();
    when(userResolver.requireCurrentUser())
        .thenReturn(
            new EmhareCurrentUser(
                actorUserId,
                actorUserId,
                "applicant@example.test",
                "applicant",
                "Applicant",
                Set.of("applicant")));
    when(malwareScanner.scan(any())).thenReturn(MalwareScanner.ScanResult.safe());
    when(s3Client.headBucket(any(java.util.function.Consumer.class)))
        .thenReturn(HeadBucketResponse.builder().build());
    when(s3Client.putObject(any(PutObjectRequest.class), any(RequestBody.class)))
        .thenReturn(PutObjectResponse.builder().versionId("object-version-1").build());
    when(repository.saveAndFlush(any(UploadedDocument.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));
    UploadedDocumentService service =
        new UploadedDocumentService(
            org.mockito.Mockito.mock(
                zw.ac.uz.emhare.documentsreporting.integration.http
                    .ResearchEvidenceAccessHttpService.class),
            repository,
            new DocumentContentInspector(),
            malwareScanner,
            mock(DocumentVerificationOutboxService.class),
            userResolver,
            s3Client,
            mock(S3Presigner.class),
            new DocumentsStorageProperties(
                "http://localhost:9000",
                "us-east-1",
                "access-key",
                "secret-key",
                "documents",
                true,
                300,
                1_000_000),
            documentOcrService,
            Clock.fixed(Instant.parse("2026-08-08T18:00:00Z"), ZoneOffset.UTC));
    TransactionSynchronizationManager.initSynchronization();

    service.upload(
        "APPLICATION",
        UUID.randomUUID(),
        "NATIONAL_ID",
        null,
        new MockMultipartFile("file", "identity.pdf", "application/pdf", "%PDF-1.7".getBytes()));

    InOrder trustedPipeline = inOrder(malwareScanner, repository, documentOcrService);
    trustedPipeline.verify(malwareScanner).scan(any());
    trustedPipeline.verify(repository).saveAndFlush(any(UploadedDocument.class));
    trustedPipeline.verify(documentOcrService).queue(any(UploadedDocument.class));
  }

  @Test
  void uploadAcceptsInstitutionOwnedPngBrandAsset() {
    UploadedDocumentRepository repository =
        org.mockito.Mockito.mock(UploadedDocumentRepository.class);
    EmhareCurrentUserResolver userResolver =
        org.mockito.Mockito.mock(EmhareCurrentUserResolver.class);
    S3Client s3Client = org.mockito.Mockito.mock(S3Client.class);
    UUID actorUserId = UUID.randomUUID();
    when(userResolver.requireCurrentUser())
        .thenReturn(
            new EmhareCurrentUser(
                actorUserId,
                actorUserId,
                "admin@example.test",
                "system-admin",
                "System Admin",
                Set.of("system-admin")));
    when(s3Client.headBucket(any(java.util.function.Consumer.class)))
        .thenReturn(HeadBucketResponse.builder().build());
    when(s3Client.putObject(any(PutObjectRequest.class), any(RequestBody.class)))
        .thenReturn(PutObjectResponse.builder().versionId("institution-logo-version-1").build());
    when(repository.saveAndFlush(any(UploadedDocument.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));
    UploadedDocumentService service = service(repository, userResolver, s3Client, 1_000_000);
    TransactionSynchronizationManager.initSynchronization();

    var summary =
        service.upload(
            "INSTITUTION",
            UUID.randomUUID(),
            "INSTITUTION_LOGO",
            null,
            new MockMultipartFile(
                "file",
                "institution-logo.png",
                "image/png",
                new byte[] {(byte) 0x89, 'P', 'N', 'G', 0x0d, 0x0a, 0x1a, 0x0a, 0x01}));

    assertEquals(UploadedDocument.OwnerType.INSTITUTION, summary.ownerType());
    assertEquals("INSTITUTION_LOGO", summary.documentTypeCode());
    assertEquals("image/png", summary.mimeType());
  }

  @Test
  void applicantCanReplaceOwnPendingDocumentBeforeStaffVerification() {
    UploadedDocumentRepository repository = mock(UploadedDocumentRepository.class);
    EmhareCurrentUserResolver userResolver = mock(EmhareCurrentUserResolver.class);
    S3Client s3Client = mock(S3Client.class);
    UUID actorUserId = UUID.randomUUID();
    UUID applicationId = UUID.randomUUID();
    UUID pendingDocumentId = UUID.randomUUID();
    UploadedDocument pendingDocument =
        new UploadedDocument(
            UploadedDocument.OwnerType.APPLICATION,
            applicationId,
            "IDENTITY_DOCUMENT",
            "incorrect.pdf",
            "documents",
            "uploads/application/incorrect.pdf",
            null,
            "application/pdf",
            128,
            "5ed7c46ae7d12e2c019a1aadcad8e3114518c0b88a0bf6a2de003aee82ebdd13",
            actorUserId,
            Instant.parse("2026-08-08T18:00:00Z"),
            null);
    org.springframework.test.util.ReflectionTestUtils.setField(
        pendingDocument, "id", pendingDocumentId);
    when(userResolver.requireCurrentUser())
        .thenReturn(
            new EmhareCurrentUser(
                actorUserId,
                actorUserId,
                "applicant@example.test",
                "applicant",
                "Applicant",
                Set.of("applicant")));
    when(repository.findByIdAndDeletedAtIsNull(pendingDocumentId))
        .thenReturn(Optional.of(pendingDocument));
    when(repository.saveAndFlush(any(UploadedDocument.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));
    when(s3Client.headBucket(any(java.util.function.Consumer.class)))
        .thenReturn(HeadBucketResponse.builder().build());
    when(s3Client.putObject(any(PutObjectRequest.class), any(RequestBody.class)))
        .thenReturn(PutObjectResponse.builder().versionId("replacement-version").build());
    UploadedDocumentService service = service(repository, userResolver, s3Client, 1_000_000);
    TransactionSynchronizationManager.initSynchronization();

    var replacement =
        service.upload(
            "APPLICATION",
            applicationId,
            "IDENTITY_DOCUMENT",
            pendingDocumentId,
            new MockMultipartFile(
                "file", "national-id.pdf", "application/pdf", "%PDF-1.7".getBytes()));

    assertEquals(pendingDocumentId, replacement.replacesDocumentId());
  }

  @Test
  void downloadSignsInlinePreviewsSeparatelyFromAttachmentDownloads() throws Exception {
    UploadedDocumentRepository repository = mock(UploadedDocumentRepository.class);
    EmhareCurrentUserResolver userResolver = mock(EmhareCurrentUserResolver.class);
    S3Client s3Client = mock(S3Client.class);
    S3Presigner s3Presigner = mock(S3Presigner.class);
    PresignedGetObjectRequest presignedRequest = mock(PresignedGetObjectRequest.class);
    UUID actorUserId = UUID.randomUUID();
    UUID documentId = UUID.randomUUID();
    UploadedDocument document =
        new UploadedDocument(
            UploadedDocument.OwnerType.APPLICATION,
            UUID.randomUUID(),
            "IDENTITY_DOCUMENT",
            "national-id.pdf",
            "documents",
            "uploads/application/national-id.pdf",
            null,
            "application/pdf",
            128,
            "5ed7c46ae7d12e2c019a1aadcad8e3114518c0b88a0bf6a2de003aee82ebdd13",
            actorUserId,
            Instant.parse("2026-08-08T18:00:00Z"),
            null);
    when(userResolver.requireCurrentUser())
        .thenReturn(
            new EmhareCurrentUser(
                actorUserId,
                actorUserId,
                "reviewer@example.test",
                "reviewer",
                "Reviewer",
                Set.of("admissions-officer")));
    when(repository.findByIdAndDeletedAtIsNull(documentId)).thenReturn(Optional.of(document));
    when(presignedRequest.url())
        .thenReturn(URI.create("http://localhost:9000/documents/national-id.pdf").toURL());
    when(s3Presigner.presignGetObject(any(GetObjectPresignRequest.class)))
        .thenReturn(presignedRequest);
    UploadedDocumentService service =
        new UploadedDocumentService(
            org.mockito.Mockito.mock(
                zw.ac.uz.emhare.documentsreporting.integration.http
                    .ResearchEvidenceAccessHttpService.class),
            repository,
            new DocumentContentInspector(),
            content -> MalwareScanner.ScanResult.safe(),
            mock(DocumentVerificationOutboxService.class),
            userResolver,
            s3Client,
            s3Presigner,
            new DocumentsStorageProperties(
                "http://localhost:9000",
                "us-east-1",
                "access-key",
                "secret-key",
                "documents",
                true,
                300,
                1_000_000),
            mock(DocumentOcrService.class),
            Clock.fixed(Instant.parse("2026-08-08T18:00:00Z"), ZoneOffset.UTC));

    service.download(documentId, "inline");
    service.download(documentId, "attachment");

    ArgumentCaptor<GetObjectPresignRequest> requestCaptor =
        ArgumentCaptor.forClass(GetObjectPresignRequest.class);
    verify(s3Presigner, times(2)).presignGetObject(requestCaptor.capture());
    assertEquals(
        "inline; filename=\"national-id.pdf\"",
        requestCaptor.getAllValues().get(0).getObjectRequest().responseContentDisposition());
    assertEquals(
        "attachment; filename=\"national-id.pdf\"",
        requestCaptor.getAllValues().get(1).getObjectRequest().responseContentDisposition());
    assertThrows(IllegalArgumentException.class, () -> service.download(documentId, "unsupported"));
  }

  private UploadedDocumentService service(
      UploadedDocumentRepository repository,
      EmhareCurrentUserResolver userResolver,
      S3Client s3Client,
      long maximumUploadBytes) {
    return new UploadedDocumentService(
        org.mockito.Mockito.mock(
            zw.ac.uz.emhare.documentsreporting.integration.http.ResearchEvidenceAccessHttpService
                .class),
        repository,
        new DocumentContentInspector(),
        content -> MalwareScanner.ScanResult.safe(),
        org.mockito.Mockito.mock(DocumentVerificationOutboxService.class),
        userResolver,
        s3Client,
        org.mockito.Mockito.mock(S3Presigner.class),
        new DocumentsStorageProperties(
            "http://localhost:9000",
            "us-east-1",
            "access-key",
            "secret-key",
            "documents",
            true,
            300,
            maximumUploadBytes),
        mock(DocumentOcrService.class),
        Clock.fixed(Instant.parse("2026-08-08T18:00:00Z"), ZoneOffset.UTC));
  }

  @Test
  void quarantinesDetectedMalwareWithoutCreatingATrustedDocument() {
    UploadedDocumentRepository repository = mock(UploadedDocumentRepository.class);
    EmhareCurrentUserResolver userResolver = mock(EmhareCurrentUserResolver.class);
    S3Client s3Client = mock(S3Client.class);
    UUID actorUserId = UUID.randomUUID();
    when(userResolver.requireCurrentUser())
        .thenReturn(
            new EmhareCurrentUser(
                actorUserId,
                actorUserId,
                "applicant@example.test",
                "applicant",
                "Applicant",
                Set.of("applicant")));
    when(s3Client.headBucket(any(java.util.function.Consumer.class)))
        .thenReturn(HeadBucketResponse.builder().build());
    when(s3Client.putObject(any(PutObjectRequest.class), any(RequestBody.class)))
        .thenReturn(PutObjectResponse.builder().versionId("quarantine-version").build());
    UploadedDocumentService service =
        new UploadedDocumentService(
            org.mockito.Mockito.mock(
                zw.ac.uz.emhare.documentsreporting.integration.http
                    .ResearchEvidenceAccessHttpService.class),
            repository,
            new DocumentContentInspector(),
            content -> MalwareScanner.ScanResult.infected("stream: Eicar-Test-Signature FOUND"),
            mock(DocumentVerificationOutboxService.class),
            userResolver,
            s3Client,
            mock(S3Presigner.class),
            new DocumentsStorageProperties(
                "http://localhost:9000",
                "us-east-1",
                "access-key",
                "secret-key",
                "documents",
                true,
                300,
                1_000_000),
            mock(DocumentOcrService.class),
            Clock.fixed(Instant.parse("2026-08-08T18:00:00Z"), ZoneOffset.UTC));

    assertThrows(
        IllegalArgumentException.class,
        () ->
            service.upload(
                "APPLICATION",
                UUID.randomUUID(),
                "IDENTITY_DOCUMENT",
                null,
                new MockMultipartFile(
                    "file", "identity.pdf", "application/pdf", "%PDF-1.7\nEICAR".getBytes())));

    ArgumentCaptor<PutObjectRequest> requestCaptor =
        ArgumentCaptor.forClass(PutObjectRequest.class);
    verify(s3Client).putObject(requestCaptor.capture(), any(RequestBody.class));
    assertEquals(true, requestCaptor.getValue().key().startsWith("quarantine/application/"));
    verify(repository, never()).saveAndFlush(any(UploadedDocument.class));
  }

  @org.junit.jupiter.params.ParameterizedTest
  @org.junit.jupiter.params.provider.ValueSource(booleans = {true, false})
  void requiresFinanceSetupPermissionForPublicLogos(boolean systemAdministrator) {
    var repository = mock(UploadedDocumentRepository.class);
    var users = mock(EmhareCurrentUserResolver.class);
    var id = UUID.randomUUID();
    var s3 = mock(S3Client.class);
    var service = service(repository, users, s3, 1000000);
    when(users.requireCurrentUser())
        .thenReturn(
            new EmhareCurrentUser(
                id, id, "applicant@example.test", "applicant", "Applicant", Set.of()));
    var logo =
        new MockMultipartFile(
            "file",
            "logo.png",
            "image/png",
            new byte[] {(byte) 0x89, 'P', 'N', 'G', 13, 10, 26, 10, 1});
    var context = org.springframework.security.core.context.SecurityContextHolder.getContext();
    assertThrows(
        org.springframework.security.access.AccessDeniedException.class,
        () -> service.upload("FINANCE_RECORD", id, "PAYMENT_METHOD_LOGO", null, logo));
    if (systemAdministrator) {
      when(users.requireCurrentUser())
          .thenReturn(
              new EmhareCurrentUser(
                  id,
                  id,
                  "administrator@example.test",
                  "administrator",
                  "Administrator",
                  Set.of("system-admin")));
      assertThrows(
          org.springframework.security.access.AccessDeniedException.class,
          () -> service.upload("APPLICATION", id, "PAYMENT_METHOD_LOGO", null, logo));
    }
    context.setAuthentication(
        new org.springframework.security.authentication.TestingAuthenticationToken(
            "manager",
            "fixture",
            systemAdministrator ? "ROLE_system-admin" : "PERM_FINANCE_PAYMENT_DEFAULTS_MANAGE"));
    try {
      assertThrows(
          IllegalArgumentException.class,
          () ->
              service.upload(
                  "FINANCE_RECORD",
                  id,
                  "PAYMENT_METHOD_LOGO",
                  null,
                  new MockMultipartFile(
                      "file", "logo.pdf", "application/pdf", "%PDF-1".getBytes())));
      when(s3.headBucket(any(java.util.function.Consumer.class)))
          .thenReturn(HeadBucketResponse.builder().build());
      when(s3.putObject(any(PutObjectRequest.class), any(RequestBody.class)))
          .thenReturn(PutObjectResponse.builder().versionId("v1").build());
      when(repository.saveAndFlush(any(UploadedDocument.class)))
          .thenAnswer(call -> call.getArgument(0));
      TransactionSynchronizationManager.initSynchronization();
      var saved = service.upload("FINANCE_RECORD", id, "PAYMENT_METHOD_LOGO", null, logo);
      var captor = ArgumentCaptor.forClass(UploadedDocument.class);
      verify(repository).saveAndFlush(captor.capture());
      var document = captor.getValue();
      var documentId = UUID.randomUUID();
      when(repository.findByIdAndDeletedAtIsNull(documentId))
          .thenReturn(java.util.Optional.of(document));
      org.springframework.security.core.context.SecurityContextHolder.clearContext();
      var applicantId = UUID.randomUUID();
      when(users.requireCurrentUser())
          .thenReturn(
              new EmhareCurrentUser(
                  applicantId, applicantId, "second@example.test", "second", "Other", Set.of()));
      assertEquals("PAYMENT_METHOD_LOGO", service.document(documentId).documentTypeCode());
      assertEquals("image/png", saved.mimeType());
    } finally {
      org.springframework.security.core.context.SecurityContextHolder.clearContext();
    }
  }
}
