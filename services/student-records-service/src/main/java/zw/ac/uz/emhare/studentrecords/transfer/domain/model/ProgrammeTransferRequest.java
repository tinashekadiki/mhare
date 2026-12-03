package zw.ac.uz.emhare.studentrecords.transfer.domain.model;

import jakarta.persistence.*;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.envers.Audited;
import org.hibernate.type.SqlTypes;
import zw.ac.uz.emhare.common.persistence.MakerCheckerEntity;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentProfile;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentProgrammeEnrolment;

/**
 * @author Tinashe K
 */
@Audited
@Entity
@Table(name = "programme_transfer_requests")
@SQLRestriction("deleted_at IS NULL")
public class ProgrammeTransferRequest extends MakerCheckerEntity {
  public enum Status {
    REQUESTED,
    IN_REVIEW,
    REJECTED,
    APPLIED
  }

  public enum Kind {
    PROGRAMME_CHANGE,
    INTERNAL_TRANSFER,
    SPECIALISATION_CHANGE
  }

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "student_id", nullable = false)
  private StudentProfile student;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "source_enrolment_id", nullable = false)
  private StudentProgrammeEnrolment sourceEnrolment;

  @Column(name = "target_programme_id", nullable = false)
  private UUID targetProgrammeId;

  @Column(name = "target_programme_version_id", nullable = false)
  private UUID targetProgrammeVersionId;

  @Column(name = "target_programme_code", nullable = false, length = 50)
  private String targetProgrammeCode;

  @Column(name = "target_programme_name", nullable = false, length = 200)
  private String targetProgrammeName;

  @Column(name = "source_academic_unit_id", nullable = false)
  private UUID sourceAcademicUnitId;

  @Column(name = "source_academic_unit_name", nullable = false, length = 180)
  private String sourceAcademicUnitName;

  @Column(name = "target_academic_unit_id", nullable = false)
  private UUID targetAcademicUnitId;

  @Column(name = "target_academic_unit_name", nullable = false, length = 180)
  private String targetAcademicUnitName;

  @Column(name = "source_faculty_id", nullable = false)
  private UUID sourceFacultyId;

  @Column(name = "source_faculty_name", nullable = false, length = 180)
  private String sourceFacultyName;

  @Column(name = "target_faculty_id", nullable = false)
  private UUID targetFacultyId;

  @Column(name = "target_faculty_name", nullable = false, length = 180)
  private String targetFacultyName;

  @Column(name = "same_faculty", nullable = false)
  private boolean sameFaculty;

  @Enumerated(EnumType.STRING)
  @Column(name = "transfer_kind", nullable = false, length = 30)
  private Kind transferKind;

  @Column(name = "requested_specialisation", length = 200)
  private String requestedSpecialisation;

  @Column(name = "effective_date", nullable = false)
  private LocalDate effectiveDate;

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "equivalence_evidence_json", nullable = false, columnDefinition = "jsonb")
  private String equivalenceEvidenceJson;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 20)
  private Status status;

  @Enumerated(EnumType.STRING)
  @Column(name = "current_decision_stage", length = 40)
  private ProgrammeTransferDecision.Stage currentDecisionStage;

  @Column(nullable = false, length = 1000)
  private String reason;

  @Column(name = "requested_by_user_id", nullable = false)
  private UUID requestedByUserId;

  @Column(name = "requested_at", nullable = false)
  private Instant requestedAt;

  @Column(name = "decided_by_user_id")
  private UUID decidedByUserId;

  @Column(name = "decided_at")
  private Instant decidedAt;

  @Column(name = "decision_reason", length = 1000)
  private String decisionReason;

  @OneToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "created_enrolment_id")
  private StudentProgrammeEnrolment createdEnrolment;

  @Column(name = "applied_at")
  private Instant appliedAt;

  protected ProgrammeTransferRequest() {}

  public ProgrammeTransferRequest(
      StudentProfile student,
      StudentProgrammeEnrolment sourceEnrolment,
      UUID targetProgrammeId,
      UUID targetProgrammeVersionId,
      String targetProgrammeCode,
      String targetProgrammeName,
      UUID sourceAcademicUnitId,
      String sourceAcademicUnitName,
      UUID targetAcademicUnitId,
      String targetAcademicUnitName,
      UUID sourceFacultyId,
      String sourceFacultyName,
      UUID targetFacultyId,
      String targetFacultyName,
      boolean sameFaculty,
      Kind transferKind,
      String requestedSpecialisation,
      LocalDate effectiveDate,
      String equivalenceEvidenceJson,
      String reason,
      UUID requester,
      Instant requestedAt) {
    if (student == null
        || sourceEnrolment == null
        || !sourceEnrolment.isActive()
        || !sourceEnrolment.getStudent().getId().equals(student.getId())) {
      throw new IllegalArgumentException(
          "Transfer requires the student's active source enrolment.");
    }
    if (sourceEnrolment.getProgrammeId().equals(targetProgrammeId)
        && transferKind != Kind.SPECIALISATION_CHANGE) {
      throw new IllegalArgumentException(
          "The target programme must differ from the source programme.");
    }
    this.student = student;
    this.sourceEnrolment = sourceEnrolment;
    this.targetProgrammeId = java.util.Objects.requireNonNull(targetProgrammeId);
    this.targetProgrammeVersionId = java.util.Objects.requireNonNull(targetProgrammeVersionId);
    this.targetProgrammeCode = requireText(targetProgrammeCode, "Target programme code");
    this.targetProgrammeName = requireText(targetProgrammeName, "Target programme name");
    this.sourceAcademicUnitId = java.util.Objects.requireNonNull(sourceAcademicUnitId);
    this.sourceAcademicUnitName = requireText(sourceAcademicUnitName, "Source academic unit name");
    this.targetAcademicUnitId = java.util.Objects.requireNonNull(targetAcademicUnitId);
    this.targetAcademicUnitName = requireText(targetAcademicUnitName, "Target academic unit name");
    this.sourceFacultyId = java.util.Objects.requireNonNull(sourceFacultyId);
    this.sourceFacultyName = requireText(sourceFacultyName, "Source faculty name");
    this.targetFacultyId = java.util.Objects.requireNonNull(targetFacultyId);
    this.targetFacultyName = requireText(targetFacultyName, "Target faculty name");
    this.sameFaculty = sameFaculty;
    this.transferKind = java.util.Objects.requireNonNull(transferKind);
    this.requestedSpecialisation = blankToNull(requestedSpecialisation);
    this.effectiveDate = java.util.Objects.requireNonNull(effectiveDate);
    this.equivalenceEvidenceJson = equivalenceEvidenceJson == null ? "{}" : equivalenceEvidenceJson;
    this.status = Status.REQUESTED;
    this.currentDecisionStage = ProgrammeTransferDecision.Stage.CURRENT_DEPARTMENT_REVIEW;
    this.reason = requireReason(reason);
    this.requestedByUserId = java.util.Objects.requireNonNull(requester);
    this.requestedAt = java.util.Objects.requireNonNull(requestedAt);
  }

  public void reject(UUID decisionMaker, String decisionReason, Instant decidedAt) {
    requireDecisionMaker(decisionMaker);
    requireRequested();
    String validatedReason = requireText(decisionReason, "Decision reason");
    Instant validatedDecisionTime = java.util.Objects.requireNonNull(decidedAt);
    this.status = Status.REJECTED;
    this.decidedByUserId = decisionMaker;
    this.decisionReason = validatedReason;
    this.decidedAt = validatedDecisionTime;
    this.currentDecisionStage = null;
  }

  public void advanceTo(ProgrammeTransferDecision.Stage nextStage) {
    requireRequestedOrInReview();
    this.status = Status.IN_REVIEW;
    this.currentDecisionStage = java.util.Objects.requireNonNull(nextStage);
  }

  public void approveAndApply(
      UUID decisionMaker,
      String decisionReason,
      Instant decidedAt,
      StudentProgrammeEnrolment createdEnrolment) {
    requireDecisionMaker(decisionMaker);
    requireRequested();
    if (currentDecisionStage != ProgrammeTransferDecision.Stage.REGISTRY_FINAL_APPROVAL) {
      throw new IllegalStateException(
          "Programme transfer can only be applied after Registry final approval.");
    }
    String validatedReason = requireText(decisionReason, "Decision reason");
    Instant validatedDecisionTime = java.util.Objects.requireNonNull(decidedAt);
    StudentProgrammeEnrolment validatedCreatedEnrolment =
        java.util.Objects.requireNonNull(createdEnrolment);
    this.status = Status.APPLIED;
    this.decidedByUserId = decisionMaker;
    this.decisionReason = validatedReason;
    this.decidedAt = validatedDecisionTime;
    this.createdEnrolment = validatedCreatedEnrolment;
    this.appliedAt = validatedDecisionTime;
    this.currentDecisionStage = null;
  }

  private void requireDecisionMaker(UUID actor) {
    if (!recordDecisionIfAllowed("decision", actor, requestedByUserId)) {
      throw new IllegalStateException(
          "A programme transfer must be decided by another authorised user.");
    }
  }

  private void requireRequested() {
    requireRequestedOrInReview();
  }

  private void requireRequestedOrInReview() {
    if (status != Status.REQUESTED && status != Status.IN_REVIEW) {
      throw new IllegalStateException("Only a pending transfer can be decided.");
    }
  }

  private static String requireReason(String value) {
    String reason = requireText(value, "Transfer reason");
    if (reason.length() < 10)
      throw new IllegalArgumentException("Transfer reason must contain at least 10 characters.");
    return reason;
  }

  private static String requireText(String value, String label) {
    if (value == null || value.isBlank())
      throw new IllegalArgumentException(label + " is required.");
    return value.trim();
  }

  private static String blankToNull(String value) {
    return value == null || value.isBlank() ? null : value.trim();
  }

  public StudentProfile getStudent() {
    return student;
  }

  public StudentProgrammeEnrolment getSourceEnrolment() {
    return sourceEnrolment;
  }

  public UUID getTargetProgrammeId() {
    return targetProgrammeId;
  }

  public UUID getTargetProgrammeVersionId() {
    return targetProgrammeVersionId;
  }

  public String getTargetProgrammeCode() {
    return targetProgrammeCode;
  }

  public String getTargetProgrammeName() {
    return targetProgrammeName;
  }

  public UUID getSourceAcademicUnitId() {
    return sourceAcademicUnitId;
  }

  public String getSourceAcademicUnitName() {
    return sourceAcademicUnitName;
  }

  public UUID getTargetAcademicUnitId() {
    return targetAcademicUnitId;
  }

  public String getTargetAcademicUnitName() {
    return targetAcademicUnitName;
  }

  public UUID getSourceFacultyId() {
    return sourceFacultyId;
  }

  public String getSourceFacultyName() {
    return sourceFacultyName;
  }

  public UUID getTargetFacultyId() {
    return targetFacultyId;
  }

  public String getTargetFacultyName() {
    return targetFacultyName;
  }

  public boolean isSameFaculty() {
    return sameFaculty;
  }

  public Kind getTransferKind() {
    return transferKind;
  }

  public String getRequestedSpecialisation() {
    return requestedSpecialisation;
  }

  public LocalDate getEffectiveDate() {
    return effectiveDate;
  }

  public String getEquivalenceEvidenceJson() {
    return equivalenceEvidenceJson;
  }

  public Status getStatus() {
    return status;
  }

  public ProgrammeTransferDecision.Stage getCurrentDecisionStage() {
    return currentDecisionStage;
  }

  public String getReason() {
    return reason;
  }

  public UUID getRequestedByUserId() {
    return requestedByUserId;
  }

  public Instant getRequestedAt() {
    return requestedAt;
  }

  public UUID getDecidedByUserId() {
    return decidedByUserId;
  }

  public Instant getDecidedAt() {
    return decidedAt;
  }

  public String getDecisionReason() {
    return decisionReason;
  }

  public StudentProgrammeEnrolment getCreatedEnrolment() {
    return createdEnrolment;
  }

  public Instant getAppliedAt() {
    return appliedAt;
  }
}
