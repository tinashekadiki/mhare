package zw.ac.uz.emhare.studentrecords.registration.eligibility.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.envers.Audited;
import zw.ac.uz.emhare.common.persistence.AuditableEntity;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentProfile;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentProgrammeEnrolment;

/** A versioned Finance-owned registration-clearance fact. @author Tinashe K */
@Audited
@Entity
@Table(name = "student_financial_clearance_projections")
@SQLRestriction("deleted_at IS NULL")
public class StudentFinancialClearanceProjection extends AuditableEntity {

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "student_id", nullable = false)
  private StudentProfile student;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "programme_enrolment_id", nullable = false)
  private StudentProgrammeEnrolment programmeEnrolment;

  @Column(name = "academic_period_id", nullable = false)
  private UUID academicPeriodId;

  @Column(nullable = false)
  private boolean cleared;

  @Column(name = "clearance_code", nullable = false, length = 80)
  private String clearanceCode;

  @Column(nullable = false, length = 1000)
  private String reason;

  @Column(name = "request_event_id", updatable = false)
  private UUID requestEventId;

  public void associateRequest(UUID requestId) {
    if (requestEventId != null && !requestEventId.equals(requestId))
      throw new IllegalStateException("Finance clearance belongs to another request.");
    requestEventId = requestId;
  }

  @Column(name = "source_clearance_id", nullable = false)
  private UUID sourceClearanceId;

  @Column(name = "source_version", nullable = false)
  private long sourceVersion;

  @Column(name = "checked_at", nullable = false)
  private Instant checkedAt;

  protected StudentFinancialClearanceProjection() {}

  public StudentFinancialClearanceProjection(
      StudentProfile student,
      StudentProgrammeEnrolment programmeEnrolment,
      UUID academicPeriodId,
      boolean cleared,
      String clearanceCode,
      String reason,
      UUID sourceClearanceId,
      long sourceVersion,
      Instant checkedAt) {
    this.student = java.util.Objects.requireNonNull(student);
    this.programmeEnrolment = java.util.Objects.requireNonNull(programmeEnrolment);
    this.academicPeriodId = java.util.Objects.requireNonNull(academicPeriodId);
    this.sourceClearanceId = java.util.Objects.requireNonNull(sourceClearanceId);
    update(cleared, clearanceCode, reason, sourceVersion, checkedAt);
  }

  public void update(
      boolean cleared, String clearanceCode, String reason, long sourceVersion, Instant checkedAt) {
    if (sourceVersion < this.sourceVersion) {
      throw new IllegalStateException(
          "A stale financial-clearance projection cannot replace a newer version.");
    }
    this.cleared = cleared;
    this.clearanceCode = requireText(clearanceCode, "Clearance code");
    this.reason = requireText(reason, "Clearance reason");
    this.sourceVersion = sourceVersion;
    this.checkedAt = java.util.Objects.requireNonNull(checkedAt);
  }

  private static String requireText(String value, String label) {
    if (value == null || value.isBlank()) {
      throw new IllegalArgumentException(label + " is required.");
    }
    return value.trim();
  }

  public StudentProfile getStudent() {
    return student;
  }

  public StudentProgrammeEnrolment getProgrammeEnrolment() {
    return programmeEnrolment;
  }

  public UUID getAcademicPeriodId() {
    return academicPeriodId;
  }

  public boolean isCleared() {
    return cleared;
  }

  public String getClearanceCode() {
    return clearanceCode;
  }

  public String getReason() {
    return reason;
  }

  public UUID getSourceClearanceId() {
    return sourceClearanceId;
  }

  public long getSourceVersion() {
    return sourceVersion;
  }

  public Instant getCheckedAt() {
    return checkedAt;
  }
}
