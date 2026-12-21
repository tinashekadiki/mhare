package zw.ac.uz.emhare.studentrecords.reporting.registration.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.envers.Audited;
import org.hibernate.type.SqlTypes;
import zw.ac.uz.emhare.common.persistence.AuditableEntity;

/** Tracks one asynchronous registration export. @author Tinashe K */
@Audited
@Entity
@Table(name = "registration_report_requests")
@SQLRestriction("deleted_at IS NULL")
public class RegistrationReportRequest extends AuditableEntity {
  public enum OutputFormat {
    PDF,
    XLSX,
    CSV
  }

  public enum Status {
    REQUESTED,
    GENERATING,
    COMPLETED,
    FAILED
  }

  @Enumerated(EnumType.STRING)
  @Column(name = "report_type", nullable = false, length = 40)
  private RegistrationReportType reportType;

  @Enumerated(EnumType.STRING)
  @Column(name = "output_format", nullable = false, length = 10)
  private OutputFormat outputFormat;

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "scope_json", nullable = false, columnDefinition = "jsonb")
  private String scopeJson;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 20)
  private Status status;

  @Column(name = "requested_by_user_id", nullable = false)
  private UUID requestedByUserId;

  @Column(name = "requested_at", nullable = false)
  private Instant requestedAt;

  @Column(name = "generated_document_id")
  private UUID generatedDocumentId;

  @Column(name = "completed_at")
  private Instant completedAt;

  @Column(name = "failure_reason", length = 1000)
  private String failureReason;

  @Column(name = "snapshot_pending", nullable = false)
  private boolean snapshotPending;

  public void generating() {
    snapshotPending = false;
    status = Status.GENERATING;
  }

  protected RegistrationReportRequest() {}

  public RegistrationReportRequest(
      RegistrationReportType reportType,
      OutputFormat outputFormat,
      String scopeJson,
      UUID requester,
      Instant requestedAt) {
    this.reportType = java.util.Objects.requireNonNull(reportType);
    this.outputFormat = java.util.Objects.requireNonNull(outputFormat);
    this.scopeJson = scopeJson == null ? "{}" : scopeJson;
    this.status = Status.REQUESTED;
    snapshotPending = true;
    this.requestedByUserId = java.util.Objects.requireNonNull(requester);
    this.requestedAt = java.util.Objects.requireNonNull(requestedAt);
  }

  public void complete(UUID documentId, Instant completedAt) {
    java.util.Objects.requireNonNull(documentId);
    java.util.Objects.requireNonNull(completedAt);
    if (status == Status.COMPLETED) {
      if (generatedDocumentId.equals(documentId)) return;
      throw new IllegalStateException("Report request already has a different generated document.");
    }
    if (status == Status.FAILED)
      throw new IllegalStateException("A failed report request cannot complete.");
    snapshotPending = false;
    status = Status.COMPLETED;
    generatedDocumentId = documentId;
    this.completedAt = completedAt;
    failureReason = null;
  }

  public void fail(String reason, Instant at) {
    String validatedReason = requireText(reason);
    java.util.Objects.requireNonNull(at);
    if (status == Status.COMPLETED)
      throw new IllegalStateException("A completed report cannot fail.");
    snapshotPending = false;
    status = Status.FAILED;
    failureReason = validatedReason;
    completedAt = at;
  }

  private String requireText(String value) {
    if (value == null || value.isBlank())
      throw new IllegalArgumentException("Failure reason is required.");
    return value.length() > 1000 ? value.substring(0, 1000) : value;
  }

  public RegistrationReportType getReportType() {
    return reportType;
  }

  public OutputFormat getOutputFormat() {
    return outputFormat;
  }

  public String getScopeJson() {
    return scopeJson;
  }

  public Status getStatus() {
    return status;
  }

  public UUID getRequestedByUserId() {
    return requestedByUserId;
  }

  public Instant getRequestedAt() {
    return requestedAt;
  }

  public UUID getGeneratedDocumentId() {
    return generatedDocumentId;
  }

  public Instant getCompletedAt() {
    return completedAt;
  }

  public String getFailureReason() {
    return failureReason;
  }
}
