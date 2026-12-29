package zw.ac.uz.emhare.documentsreporting.document;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.CreateBucketRequest;
import software.amazon.awssdk.services.s3.model.HeadBucketRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;
import zw.ac.uz.emhare.common.support.SupportEvents;
import zw.ac.uz.emhare.documentsreporting.document.infrastructure.persistence.GeneratedDocumentRepository;
import zw.ac.uz.emhare.documentsreporting.document.infrastructure.persistence.model.GeneratedDocument;
import zw.ac.uz.emhare.documentsreporting.infrastructure.persistence.projection.ProgressionDecisionResultProjectionRepository;
import zw.ac.uz.emhare.documentsreporting.integration.DocumentVerificationOutboxService;

/**
 * @author Tinashe K
 */
@Component
public class OfficialDocumentGenerationWorker {

  private final GeneratedDocumentRepository documentRepository;
  private final ProgressionDecisionResultProjectionRepository decisionResultRepository;
  private final OfficialResultSlipPdfRenderer pdfRenderer;
  private final OfficialOfferLetterPdfRenderer offerLetterPdfRenderer;
  private final OfficialStudentIdentityCardPdfRenderer identityCardPdfRenderer;
  private final RegistrationOperationalReportRenderer registrationReportRenderer;
  private final DocumentVerificationOutboxService outboxService;
  private final S3Client s3Client;
  private final DocumentsStorageProperties storageProperties;
  private final Clock clock;

  public OfficialDocumentGenerationWorker(
      GeneratedDocumentRepository documentRepository,
      ProgressionDecisionResultProjectionRepository decisionResultRepository,
      OfficialResultSlipPdfRenderer pdfRenderer,
      OfficialOfferLetterPdfRenderer offerLetterPdfRenderer,
      OfficialStudentIdentityCardPdfRenderer identityCardPdfRenderer,
      RegistrationOperationalReportRenderer registrationReportRenderer,
      DocumentVerificationOutboxService outboxService,
      S3Client s3Client,
      DocumentsStorageProperties storageProperties,
      Clock clock) {
    this.documentRepository = documentRepository;
    this.decisionResultRepository = decisionResultRepository;
    this.pdfRenderer = pdfRenderer;
    this.offerLetterPdfRenderer = offerLetterPdfRenderer;
    this.identityCardPdfRenderer = identityCardPdfRenderer;
    this.registrationReportRenderer = registrationReportRenderer;
    this.outboxService = outboxService;
    this.s3Client = s3Client;
    this.storageProperties = storageProperties;
    this.clock = clock;
  }

  @Scheduled(fixedDelayString = "${emhare.documents.generation-interval-ms:1000}")
  @Transactional
  public void generateQueuedDocuments() {
    Instant now = clock.instant();
    List<GeneratedDocument> documents = documentRepository.lockNextGenerationBatch(now);
    for (GeneratedDocument document : documents) {
      try {
        document.beginGeneration(clock.instant());
        RenderedDocument renderedDocument = render(document);
        String checksum = sha256(renderedDocument.content());
        ensureBucketExists();
        String storageKey = document.storageKey();
        var response =
            s3Client.putObject(
                PutObjectRequest.builder()
                    .bucket(storageProperties.bucket())
                    .key(storageKey)
                    .contentType(renderedDocument.contentType())
                    .contentLength((long) renderedDocument.content().length)
                    .metadata(
                        java.util.Map.of(
                            "sha256", checksum, "document-number", document.getDocumentNumber()))
                    .build(),
                RequestBody.fromBytes(renderedDocument.content()));
        document.markStored(
            storageProperties.bucket(),
            storageKey,
            response.versionId(),
            renderedDocument.contentType(),
            checksum,
            renderedDocument.content().length,
            renderedDocument.pageCount(),
            clock.instant());
        documentRepository.saveAndFlush(document);
        SupportEvents.job("document.generation", document.getId(), "STORED", null);
        if (document.getDocumentType() == GeneratedDocument.DocumentType.APPLICATION_FEE_RECEIPT) {
          outboxService.enqueueApplicationFeeReceiptStored(document);
        } else if (document.getDocumentType() == GeneratedDocument.DocumentType.OFFER_LETTER) {
          outboxService.enqueueOfferLetterStored(document);
        } else if (document.getDocumentType() == GeneratedDocument.DocumentType.STUDENT_ID_CARD) {
          outboxService.enqueueStudentIdentityCardStored(document);
        } else if (document.getDocumentType()
            == GeneratedDocument.DocumentType.REGISTRATION_REPORT) {
          outboxService.enqueueRegistrationReportStored(document, true, null);
        }
      } catch (RuntimeException exception) {
        document.markFailed(exception, clock.instant());
        SupportEvents.job(
            "document.generation",
            document.getId(),
            document.canRetry() ? "RETRY" : "FAILED",
            exception);
        documentRepository.saveAndFlush(document);
        SupportEvents.job("document.generation", document.getId(), "STORED", null);
        if (document.getDocumentType() == GeneratedDocument.DocumentType.REGISTRATION_REPORT
            && !document.canRetry()) {
          outboxService.enqueueRegistrationReportStored(
              document, false, document.getLastFailureReason());
        } else if (!document.canRetry()
            && document.getDocumentType() == GeneratedDocument.DocumentType.OFFER_LETTER) {
          outboxService.enqueueOfferLetterGenerationFailed(document);
        }
      }
    }
  }

  private RenderedDocument render(GeneratedDocument document) {
    return switch (document.getDocumentType()) {
      case APPLICATION_FEE_RECEIPT -> pdf(OfficialApplicationFeeReceipt.render(document));
      case OFFER_LETTER -> pdf(offerLetterPdfRenderer.render(document, document.getOfferLetter()));
      case STUDENT_ID_CARD -> pdf(identityCardPdfRenderer.render(document));
      case REGISTRATION_REPORT -> {
        var rendered = registrationReportRenderer.render(document);
        yield new RenderedDocument(
            rendered.content(), rendered.contentType(), rendered.pageCount());
      }
      case RESULT_SLIP ->
          pdf(
              pdfRenderer.render(
                  document,
                  document.getProgressionDecision(),
                  decisionResultRepository
                      .findAllByProgressionDecisionIdAndDeletedAtIsNullOrderByPublishedResultModuleCodeAsc(
                          document.getProgressionDecision().getId())
                      .stream()
                      .map(item -> item.getPublishedResult())
                      .toList()));
    };
  }

  private RenderedDocument pdf(OfficialResultSlipPdfRenderer.RenderedPdf renderedPdf) {
    return new RenderedDocument(renderedPdf.content(), "application/pdf", renderedPdf.pageCount());
  }

  private void ensureBucketExists() {
    try {
      s3Client.headBucket(HeadBucketRequest.builder().bucket(storageProperties.bucket()).build());
    } catch (S3Exception exception) {
      if (exception.statusCode() != 404) {
        throw exception;
      }
      s3Client.createBucket(
          CreateBucketRequest.builder().bucket(storageProperties.bucket()).build());
    }
  }

  private String sha256(byte[] content) {
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
    } catch (NoSuchAlgorithmException exception) {
      throw new IllegalStateException(
          "SHA-256 is unavailable for official document verification.", exception);
    }
  }

  private record RenderedDocument(byte[] content, String contentType, int pageCount) {}
}
