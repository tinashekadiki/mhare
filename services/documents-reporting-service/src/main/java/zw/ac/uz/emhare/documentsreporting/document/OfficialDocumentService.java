package zw.ac.uz.emhare.documentsreporting.document;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;
import zw.ac.uz.emhare.documentsreporting.document.api.model.DocumentResponses.DocumentDownload;
import zw.ac.uz.emhare.documentsreporting.document.api.model.DocumentResponses.DocumentSummary;
import zw.ac.uz.emhare.documentsreporting.document.infrastructure.persistence.GeneratedDocumentRepository;
import zw.ac.uz.emhare.documentsreporting.document.infrastructure.persistence.model.GeneratedDocument;
import zw.ac.uz.emhare.documentsreporting.infrastructure.persistence.projection.PublishedOfferLetterProjectionRepository;

/**
 * @author Tinashe K
 */
@Service
public class OfficialDocumentService {

  private final GeneratedDocumentRepository documentRepository;
  private final PublishedOfferLetterProjectionRepository publishedOfferLetterRepository;
  private final S3Presigner s3Presigner;
  private final DocumentsStorageProperties storageProperties;
  private final Clock clock;

  public OfficialDocumentService(
      GeneratedDocumentRepository documentRepository,
      PublishedOfferLetterProjectionRepository publishedOfferLetterRepository,
      S3Presigner s3Presigner,
      DocumentsStorageProperties storageProperties,
      Clock clock) {
    this.documentRepository = documentRepository;
    this.publishedOfferLetterRepository = publishedOfferLetterRepository;
    this.s3Presigner = s3Presigner;
    this.storageProperties = storageProperties;
    this.clock = clock;
  }

  @Transactional(readOnly = true)
  public List<DocumentSummary> documents() {
    return documentRepository.findAllByDeletedAtIsNullOrderByRequestedAtDesc().stream()
        .map(this::summary)
        .toList();
  }

  @Transactional(readOnly = true)
  public DocumentDownload download(UUID documentId, String disposition) {
    GeneratedDocument document = requireDocument(documentId);
    return download(document, disposition);
  }

  private DocumentDownload download(GeneratedDocument document, String disposition) {
    if (!"inline".equalsIgnoreCase(disposition) && !"attachment".equalsIgnoreCase(disposition)) {
      throw new IllegalArgumentException("Document disposition must be inline or attachment.");
    }
    if (document.getStatus() != GeneratedDocument.Status.STORED) {
      throw new IllegalStateException("Official document is not yet stored.");
    }
    long validitySeconds =
        Math.max(60, Math.min(storageProperties.downloadUrlValiditySeconds(), 3600));
    Instant expiresAt = clock.instant().plusSeconds(validitySeconds);
    var request =
        GetObjectRequest.builder()
            .bucket(document.getStorageBucket())
            .key(document.getStorageKey())
            .responseContentType(document.getContentType())
            .responseContentDisposition(
                ("attachment".equalsIgnoreCase(disposition) ? "attachment" : "inline")
                    + "; filename=\""
                    + document.getDocumentNumber()
                    + documentExtension(document)
                    + "\"")
            .build();
    var signedUrl =
        s3Presigner
            .presignGetObject(
                GetObjectPresignRequest.builder()
                    .signatureDuration(Duration.ofSeconds(validitySeconds))
                    .getObjectRequest(request)
                    .build())
            .url();
    return new DocumentDownload(
        document.getId(),
        document.getDocumentNumber(),
        document.getContentType(),
        document.getChecksumSha256(),
        storageProperties.downloadUrl(signedUrl),
        expiresAt);
  }

  @Transactional(readOnly = true)
  public DocumentDownload applicantOfferDownload(
      UUID documentId, UUID applicantUserId, String disposition) {
    GeneratedDocument document = requireDocument(documentId);
    if (document.getDocumentType() == GeneratedDocument.DocumentType.APPLICATION_FEE_RECEIPT) {
      if (applicantUserId == null || !applicantUserId.equals(document.getOwnerUserId()))
        throw new org.springframework.security.access.AccessDeniedException(
            "This receipt belongs to another applicant.");
      return download(document, disposition);
    }
    var currentPublication =
        publishedOfferLetterRepository
            .findByGeneratedDocumentIdAndCurrentPublicationTrue(documentId)
            .filter(
                publication ->
                    applicantUserId != null
                        && applicantUserId.equals(publication.getApplicantUserId()))
            .orElse(null);
    if (document.getOfferLetter() == null || currentPublication == null) {
      throw new org.springframework.security.access.AccessDeniedException(
          "The published offer letter does not belong to this applicant.");
    }
    return download(document, disposition);
  }

  @Transactional(readOnly = true)
  public DocumentDownload studentIdentityCardDownload(
      UUID documentId, UUID studentUserId, String disposition) {
    GeneratedDocument document = requireDocument(documentId);
    if (document.getDocumentType() != GeneratedDocument.DocumentType.STUDENT_ID_CARD
        || studentUserId == null
        || !studentUserId.equals(document.getOwnerUserId())) {
      throw new org.springframework.security.access.AccessDeniedException(
          "The student identity card does not belong to this student.");
    }
    return download(document, disposition);
  }

  @Transactional(readOnly = true)
  public DocumentDownload registrationReportDownload(
      UUID documentId, UUID requestingUserId, String disposition) {
    GeneratedDocument document = requireDocument(documentId);
    if (document.getDocumentType() != GeneratedDocument.DocumentType.REGISTRATION_REPORT
        || requestingUserId == null
        || !requestingUserId.equals(document.getOwnerUserId())) {
      throw new org.springframework.security.access.AccessDeniedException(
          "The registration report was not requested by this user.");
    }
    return download(document, disposition);
  }

  @Transactional
  public DocumentSummary retry(UUID documentId, long expectedVersion) {
    GeneratedDocument document = requireDocument(documentId);
    document.requestRetry(expectedVersion, clock.instant());
    return summary(documentRepository.saveAndFlush(document));
  }

  private GeneratedDocument requireDocument(UUID documentId) {
    return documentRepository
        .findByIdAndDeletedAtIsNull(documentId)
        .orElseThrow(() -> new IllegalArgumentException("Official document was not found."));
  }

  private DocumentSummary summary(GeneratedDocument document) {
    var decision = document.getProgressionDecision();
    var offerLetter = document.getOfferLetter();
    String subjectNumber;
    String decisionCode;
    String decisionLabel;
    if (document.getDocumentType() == GeneratedDocument.DocumentType.APPLICATION_FEE_RECEIPT) {
      var receipt = document.getReceiptSnapshot();
      subjectNumber = receipt.paymentReference();
      decisionCode = receipt.providerCode();
      decisionLabel = "Application fee receipt";
    } else if (document.getDocumentType() == GeneratedDocument.DocumentType.STUDENT_ID_CARD) {
      subjectNumber = document.getStudentNumber();
      decisionCode = document.getProgrammeCode();
      decisionLabel = document.getProgrammeName();
    } else if (document.getDocumentType() == GeneratedDocument.DocumentType.REGISTRATION_REPORT) {
      subjectNumber = null;
      decisionCode = document.getRegistrationReportOutputFormat().name();
      decisionLabel = document.getRegistrationReportType().name();
    } else if (decision != null) {
      subjectNumber = document.getStudentNumber();
      decisionCode = decision.getDecisionCode();
      decisionLabel = decision.getDecisionLabel();
    } else {
      subjectNumber = offerLetter.getApplicantNumber();
      decisionCode = offerLetter.getOfferType();
      decisionLabel = offerLetter.getProgrammeName();
    }
    return new DocumentSummary(
        document.getId(),
        document.getDocumentNumber(),
        document.getDocumentType(),
        subjectNumber,
        document.getAcademicPeriodCode(),
        decisionCode,
        decisionLabel,
        document.getStatus(),
        document.getTemplateCode(),
        document.getTemplateVersion(),
        document.getChecksumSha256(),
        document.getSizeBytes(),
        document.getPageCount(),
        document.getRequestedAt(),
        document.getGeneratedAt(),
        document.getGenerationAttemptCount(),
        document.getStatus() == GeneratedDocument.Status.FAILED && document.canRetry(),
        document.getLastFailureReason(),
        document.getVersion());
  }

  private String documentExtension(GeneratedDocument document) {
    if (document.getDocumentType() == GeneratedDocument.DocumentType.REGISTRATION_REPORT) {
      return "." + document.getRegistrationReportOutputFormat().extension();
    }
    return ".pdf";
  }
}
