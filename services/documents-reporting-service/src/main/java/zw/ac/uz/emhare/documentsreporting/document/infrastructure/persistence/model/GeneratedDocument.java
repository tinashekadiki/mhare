package zw.ac.uz.emhare.documentsreporting.document.infrastructure.persistence.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.envers.Audited;
import org.hibernate.type.SqlTypes;
import zw.ac.uz.emhare.common.messaging.RegistrationReportRequestedEvent;
import zw.ac.uz.emhare.common.messaging.StudentIdentityCardRequestedEvent;
import zw.ac.uz.emhare.common.persistence.AuditableEntity;
import zw.ac.uz.emhare.documentsreporting.document.*;
import zw.ac.uz.emhare.documentsreporting.infrastructure.persistence.projection.model.OfferLetterProjection;
import zw.ac.uz.emhare.documentsreporting.infrastructure.persistence.projection.model.ProgressionDecisionProjection;

/**
 * @author Tinashe K
 */
@Audited
@Entity
@Table(name = "generated_documents")
@SQLRestriction("deleted_at IS NULL")
public class GeneratedDocument extends AuditableEntity {

  private static final int MAXIMUM_GENERATION_ATTEMPTS = 10;

  public enum DocumentType {
    APPLICATION_FEE_RECEIPT,
    RESULT_SLIP,
    OFFER_LETTER,
    STUDENT_ID_CARD,
    REGISTRATION_REPORT
  }

  public enum RegistrationReportType {
    ENROLMENT,
    CLASS_LIST,
    REGISTRATION_PROGRESS,
    LIFECYCLE_CHANGES,
    LATE_REGISTRATIONS,
    AMENDMENTS,
    CAPACITY_EXCEPTIONS,
    OVERRIDE_USAGE
  }

  public enum RegistrationReportOutputFormat {
    PDF("application/pdf", "pdf"),
    CSV("text/csv; charset=UTF-8", "csv"),
    XLSX("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "xlsx");

    private final String contentType;
    private final String extension;

    RegistrationReportOutputFormat(String contentType, String extension) {
      this.contentType = contentType;
      this.extension = extension;
    }

    public String contentType() {
      return contentType;
    }

    public String extension() {
      return extension;
    }
  }

  public enum Status {
    REQUESTED,
    GENERATING,
    STORED,
    FAILED
  }

  @Column(name = "document_number", nullable = false, length = 100)
  private String documentNumber;

  @Enumerated(EnumType.STRING)
  @Column(name = "document_type", nullable = false, length = 40)
  private DocumentType documentType;

  @Column(name = "source_finance_receipt_id")
  private UUID sourceFinanceReceiptId;

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "application_fee_receipt_snapshot", columnDefinition = "jsonb")
  private zw.ac.uz.emhare.common.messaging.ApplicationFeeReceiptRequested receiptSnapshot;

  public zw.ac.uz.emhare.common.messaging.ApplicationFeeReceiptRequested getReceiptSnapshot() {
    return receiptSnapshot;
  }

  @Column(name = "student_id")
  private UUID studentId;

  @Column(name = "owner_user_id")
  private UUID ownerUserId;

  @Column(name = "student_number", length = 40)
  private String studentNumber;

  @Column(name = "programme_id")
  private UUID programmeId;

  @Column(name = "programme_version_id")
  private UUID programmeVersionId;

  @Column(name = "academic_period_id")
  private UUID academicPeriodId;

  @Column(name = "academic_period_code", length = 50)
  private String academicPeriodCode;

  @Column(name = "source_progression_decision_id")
  private UUID sourceProgressionDecisionId;

  @Column(name = "source_progression_decision_version", nullable = false)
  private int sourceProgressionDecisionVersion;

  @Column(name = "source_student_identity_card_id")
  private UUID sourceStudentIdentityCardId;

  @Column(name = "source_registration_report_request_id")
  private UUID sourceRegistrationReportRequestId;

  @Enumerated(EnumType.STRING)
  @Column(name = "registration_report_type", length = 50)
  private RegistrationReportType registrationReportType;

  @Enumerated(EnumType.STRING)
  @Column(name = "registration_report_output_format", length = 10)
  private RegistrationReportOutputFormat registrationReportOutputFormat;

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "registration_report_scope_json", columnDefinition = "jsonb")
  private String registrationReportScopeJson;

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "registration_report_columns_json", columnDefinition = "jsonb")
  private List<String> registrationReportColumns;

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "registration_report_rows_json", columnDefinition = "jsonb")
  private List<Map<String, String>> registrationReportRows;

  @Column(name = "cardholder_name", length = 400)
  private String cardholderName;

  @Column(name = "programme_code", length = 50)
  private String programmeCode;

  @Column(name = "programme_name", length = 200)
  private String programmeName;

  @Column(name = "academic_unit_code", length = 50)
  private String academicUnitCode;

  @Column(name = "academic_unit_name", length = 200)
  private String academicUnitName;

  @Column(name = "photo_document_id")
  private UUID photoDocumentId;

  @Column(name = "barcode_payload", length = 500)
  private String barcodePayload;

  @Column(name = "issue_date")
  private LocalDate issueDate;

  @Column(name = "expiry_date")
  private LocalDate expiryDate;

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "progression_decision_projection_id")
  private ProgressionDecisionProjection progressionDecision;

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "offer_letter_projection_id")
  private OfferLetterProjection offerLetter;

  @Column(name = "template_code", nullable = false, length = 80)
  private String templateCode;

  @Column(name = "template_version", nullable = false)
  private int templateVersion;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 20)
  private Status status;

  @Column(name = "storage_bucket", length = 100)
  private String storageBucket;

  @Column(name = "storage_key", length = 500)
  private String storageKey;

  @Column(name = "storage_object_version", length = 200)
  private String storageObjectVersion;

  @Column(name = "content_type", length = 100)
  private String contentType;

  @Column(name = "checksum_sha256", length = 64)
  private String checksumSha256;

  @Column(name = "size_bytes")
  private Long sizeBytes;

  @Column(name = "page_count")
  private Integer pageCount;

  @Column(name = "requested_at", nullable = false)
  private Instant requestedAt;

  @Column(name = "generation_started_at")
  private Instant generationStartedAt;

  @Column(name = "generated_at")
  private Instant generatedAt;

  @Column(name = "generation_attempt_count", nullable = false)
  private int generationAttemptCount;

  @Column(name = "next_generation_attempt_at", nullable = false)
  private Instant nextGenerationAttemptAt;

  @Column(name = "last_failure_reason", length = 1000)
  private String lastFailureReason;

  protected GeneratedDocument() {}

  public GeneratedDocument(
      zw.ac.uz.emhare.common.messaging.ApplicationFeeReceiptRequested receipt, Instant now) {
    this.documentType = DocumentType.APPLICATION_FEE_RECEIPT;
    this.documentNumber = receipt.receiptNumber();
    this.ownerUserId = receipt.ownerUserId();
    this.sourceFinanceReceiptId = receipt.receiptId();
    this.receiptSnapshot = receipt;
    this.templateCode = "APPLICATION-FEE-RECEIPT";
    this.templateVersion = 1;
    this.status = Status.REQUESTED;
    this.requestedAt = now;
    this.nextGenerationAttemptAt = now;
  }

  public GeneratedDocument(ProgressionDecisionProjection progressionDecision, Instant requestedAt) {
    this.documentNumber = "RSLIP-" + progressionDecision.getDecisionNumber();
    this.documentType = DocumentType.RESULT_SLIP;
    this.studentId = progressionDecision.getStudentId();
    this.studentNumber = progressionDecision.getStudentNumber();
    this.programmeId = progressionDecision.getProgrammeId();
    this.programmeVersionId = progressionDecision.getProgrammeVersionId();
    this.academicPeriodId = progressionDecision.getAcademicPeriodId();
    this.academicPeriodCode = progressionDecision.getAcademicPeriodCode();
    this.sourceProgressionDecisionId = progressionDecision.getSourceProgressionDecisionId();
    this.sourceProgressionDecisionVersion = progressionDecision.getDecisionVersion();
    this.progressionDecision = progressionDecision;
    this.templateCode = "OFFICIAL-RESULT-SLIP";
    this.templateVersion = 1;
    this.status = Status.REQUESTED;
    this.requestedAt = requestedAt;
    this.nextGenerationAttemptAt = requestedAt;
  }

  public GeneratedDocument(OfferLetterProjection offerLetter, Instant requestedAt) {
    this.documentNumber =
        "OFFER-" + offerLetter.getOfferNumber() + "-V" + offerLetter.getDocumentVersion();
    this.documentType = DocumentType.OFFER_LETTER;
    this.programmeId = offerLetter.getProgrammeId();
    this.sourceProgressionDecisionVersion = offerLetter.getDocumentVersion();
    this.offerLetter = offerLetter;
    this.templateCode = "OFFICIAL-OFFER-LETTER";
    this.templateVersion = 2;
    this.status = Status.REQUESTED;
    this.requestedAt = requestedAt;
    this.nextGenerationAttemptAt = requestedAt;
  }

  public GeneratedDocument(StudentIdentityCardRequestedEvent request, Instant requestedAt) {
    if (request == null
        || request.identityCardId() == null
        || request.cardVersion() < 1
        || request.studentId() == null
        || request.ownerUserId() == null
        || request.studentNumber() == null
        || request.studentNumber().isBlank()
        || request.cardholderName() == null
        || request.cardholderName().isBlank()
        || request.programmeId() == null
        || request.programmeVersionId() == null
        || request.barcodePayload() == null
        || request.barcodePayload().isBlank()
        || request.issueDate() == null
        || request.expiryDate() == null) {
      throw new IllegalArgumentException("A complete student identity-card snapshot is required.");
    }
    this.documentNumber = "SID-" + request.studentNumber() + "-V" + request.cardVersion();
    this.documentType = DocumentType.STUDENT_ID_CARD;
    this.studentId = request.studentId();
    this.ownerUserId = request.ownerUserId();
    this.studentNumber = request.studentNumber();
    this.programmeId = request.programmeId();
    this.programmeVersionId = request.programmeVersionId();
    this.sourceProgressionDecisionVersion = request.cardVersion();
    this.sourceStudentIdentityCardId = request.identityCardId();
    this.cardholderName = request.cardholderName();
    this.programmeCode = request.programmeCode();
    this.programmeName = request.programmeName();
    this.academicUnitCode = request.academicUnitCode();
    this.academicUnitName = request.academicUnitName();
    this.photoDocumentId = request.photoDocumentId();
    this.barcodePayload = request.barcodePayload();
    this.issueDate = request.issueDate();
    this.expiryDate = request.expiryDate();
    this.templateCode = "OFFICIAL-STUDENT-IDENTITY-CARD";
    this.templateVersion = 1;
    this.status = Status.REQUESTED;
    this.requestedAt = requestedAt;
    this.nextGenerationAttemptAt = requestedAt;
  }

  public GeneratedDocument(RegistrationReportRequestedEvent request, Instant requestedAt) {
    if (request == null
        || request.reportRequestId() == null
        || request.requestedByUserId() == null
        || request.reportType() == null
        || request.outputFormat() == null
        || request.scopeJson() == null
        || request.scopeJson().isBlank()
        || request.columns() == null
        || request.columns().isEmpty()
        || request.columns().stream().anyMatch(column -> column == null || column.isBlank())
        || request.rows() == null
        || request.rows().stream().anyMatch(java.util.Objects::isNull)) {
      throw new IllegalArgumentException("A complete registration-report snapshot is required.");
    }
    RegistrationReportType parsedReportType;
    RegistrationReportOutputFormat parsedOutputFormat;
    try {
      parsedReportType = RegistrationReportType.valueOf(request.reportType());
      parsedOutputFormat = RegistrationReportOutputFormat.valueOf(request.outputFormat());
    } catch (IllegalArgumentException exception) {
      throw new IllegalArgumentException(
          "Registration report type or output format is unsupported.", exception);
    }
    this.documentNumber = "REG-" + parsedReportType.name() + "-" + request.reportRequestId();
    this.documentType = DocumentType.REGISTRATION_REPORT;
    this.ownerUserId = request.requestedByUserId();
    this.sourceProgressionDecisionVersion = RegistrationReportRequestedEvent.CURRENT_SCHEMA_VERSION;
    this.sourceRegistrationReportRequestId = request.reportRequestId();
    this.registrationReportType = parsedReportType;
    this.registrationReportOutputFormat = parsedOutputFormat;
    this.registrationReportScopeJson = request.scopeJson();
    this.registrationReportColumns = List.copyOf(request.columns());
    this.registrationReportRows = request.rows().stream().map(Map::copyOf).toList();
    this.templateCode = "REGISTRATION-REPORT-" + parsedReportType.name();
    this.templateVersion = parsedOutputFormat == RegistrationReportOutputFormat.PDF ? 2 : 1;
    this.status = Status.REQUESTED;
    this.requestedAt = requestedAt;
    this.nextGenerationAttemptAt = requestedAt;
  }

  public void beginGeneration(Instant now) {
    if (status != Status.REQUESTED && status != Status.FAILED) {
      throw new IllegalStateException("Only queued or failed documents can be generated.");
    }
    if (generationAttemptCount >= MAXIMUM_GENERATION_ATTEMPTS) {
      throw new IllegalStateException("Official document exhausted its generation attempts.");
    }
    status = Status.GENERATING;
    generationStartedAt = now;
    generationAttemptCount++;
    lastFailureReason = null;
  }

  public void markStored(
      String bucket,
      String objectKey,
      String objectVersion,
      String checksum,
      long byteCount,
      int pages,
      Instant now) {
    markStored(
        bucket, objectKey, objectVersion, "application/pdf", checksum, byteCount, pages, now);
  }

  public void markStored(
      String bucket,
      String objectKey,
      String objectVersion,
      String storedContentType,
      String checksum,
      long byteCount,
      int pages,
      Instant now) {
    if (status != Status.GENERATING) {
      throw new IllegalStateException("Only a generating document can be stored.");
    }
    status = Status.STORED;
    storageBucket = bucket;
    storageKey = objectKey;
    storageObjectVersion = objectVersion;
    if (storedContentType == null || storedContentType.isBlank()) {
      throw new IllegalArgumentException("Stored document content type is required.");
    }
    contentType = storedContentType;
    checksumSha256 = checksum;
    sizeBytes = byteCount;
    pageCount = pages;
    generatedAt = now;
    nextGenerationAttemptAt = now;
  }

  public void markFailed(RuntimeException exception, Instant now) {
    if (status != Status.GENERATING) {
      throw new IllegalStateException("Only a generating document can fail.");
    }
    status = Status.FAILED;
    String message = exception.getMessage();
    lastFailureReason = message == null ? exception.getClass().getSimpleName() : message;
    if (lastFailureReason.length() > 1000) {
      lastFailureReason = lastFailureReason.substring(0, 1000);
    }
    long delaySeconds = Math.min(900L, 1L << Math.min(generationAttemptCount + 1, 9));
    nextGenerationAttemptAt = now.plus(delaySeconds, ChronoUnit.SECONDS);
  }

  public boolean canRetry() {
    return generationAttemptCount < MAXIMUM_GENERATION_ATTEMPTS;
  }

  public void requestRetry(long expectedVersion, Instant now) {
    if (getVersion() != expectedVersion) {
      throw new IllegalStateException("Official document changed. Refresh before retrying.");
    }
    if (status != Status.FAILED || !canRetry()) {
      throw new IllegalStateException(
          "Only a failed document with attempts remaining can be retried.");
    }
    status = Status.REQUESTED;
    nextGenerationAttemptAt = now;
    lastFailureReason = null;
  }

  public String storageKey() {
    if (documentType == DocumentType.APPLICATION_FEE_RECEIPT)
      return "official-application-receipts/"
          + sourceFinanceReceiptId
          + "/"
          + documentNumber
          + ".pdf";
    if (documentType == DocumentType.OFFER_LETTER) {
      return "official-offers/"
          + offerLetter.getApplicationNumber()
          + "/"
          + documentNumber
          + ".pdf";
    }
    if (documentType == DocumentType.STUDENT_ID_CARD) {
      return "official-student-cards/" + studentNumber + "/" + documentNumber + ".pdf";
    }
    if (documentType == DocumentType.REGISTRATION_REPORT) {
      return "operational-registration-reports/"
          + registrationReportType.name().toLowerCase(java.util.Locale.ROOT)
          + "/"
          + sourceRegistrationReportRequestId
          + "/"
          + documentNumber
          + "."
          + registrationReportOutputFormat.extension();
    }
    return "official-results/"
        + studentNumber
        + "/"
        + academicPeriodCode
        + "/"
        + documentNumber
        + ".pdf";
  }

  public String getDocumentNumber() {
    return documentNumber;
  }

  public DocumentType getDocumentType() {
    return documentType;
  }

  public UUID getStudentId() {
    return studentId;
  }

  public UUID getOwnerUserId() {
    return ownerUserId;
  }

  public String getStudentNumber() {
    return studentNumber;
  }

  public UUID getProgrammeId() {
    return programmeId;
  }

  public UUID getProgrammeVersionId() {
    return programmeVersionId;
  }

  public UUID getAcademicPeriodId() {
    return academicPeriodId;
  }

  public String getAcademicPeriodCode() {
    return academicPeriodCode;
  }

  public UUID getSourceStudentIdentityCardId() {
    return sourceStudentIdentityCardId;
  }

  public UUID getSourceRegistrationReportRequestId() {
    return sourceRegistrationReportRequestId;
  }

  public RegistrationReportType getRegistrationReportType() {
    return registrationReportType;
  }

  public RegistrationReportOutputFormat getRegistrationReportOutputFormat() {
    return registrationReportOutputFormat;
  }

  public String getRegistrationReportScopeJson() {
    return registrationReportScopeJson;
  }

  public List<String> getRegistrationReportColumns() {
    return registrationReportColumns == null ? List.of() : List.copyOf(registrationReportColumns);
  }

  public List<Map<String, String>> getRegistrationReportRows() {
    return registrationReportRows == null
        ? List.of()
        : registrationReportRows.stream().map(Map::copyOf).toList();
  }

  public int getSourceStudentIdentityCardVersion() {
    return sourceProgressionDecisionVersion;
  }

  public String getCardholderName() {
    return cardholderName;
  }

  public String getProgrammeCode() {
    return programmeCode;
  }

  public String getProgrammeName() {
    return programmeName;
  }

  public String getAcademicUnitCode() {
    return academicUnitCode;
  }

  public String getAcademicUnitName() {
    return academicUnitName;
  }

  public UUID getPhotoDocumentId() {
    return photoDocumentId;
  }

  public String getBarcodePayload() {
    return barcodePayload;
  }

  public LocalDate getIssueDate() {
    return issueDate;
  }

  public LocalDate getExpiryDate() {
    return expiryDate;
  }

  public ProgressionDecisionProjection getProgressionDecision() {
    return progressionDecision;
  }

  public OfferLetterProjection getOfferLetter() {
    return offerLetter;
  }

  public String getTemplateCode() {
    return templateCode;
  }

  public int getTemplateVersion() {
    return templateVersion;
  }

  public Status getStatus() {
    return status;
  }

  public String getStorageBucket() {
    return storageBucket;
  }

  public String getStorageKey() {
    return storageKey;
  }

  public String getStorageObjectVersion() {
    return storageObjectVersion;
  }

  public String getContentType() {
    return contentType;
  }

  public String getChecksumSha256() {
    return checksumSha256;
  }

  public Long getSizeBytes() {
    return sizeBytes;
  }

  public Integer getPageCount() {
    return pageCount;
  }

  public Instant getRequestedAt() {
    return requestedAt;
  }

  public Instant getGeneratedAt() {
    return generatedAt;
  }

  public int getGenerationAttemptCount() {
    return generationAttemptCount;
  }

  public String getLastFailureReason() {
    return lastFailureReason;
  }
}
