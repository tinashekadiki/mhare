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

/** A versioned Assessment-owned progression decision used for registration. @author Tinashe K */
@Audited
@Entity
@Table(name = "student_progression_projections")
@SQLRestriction("deleted_at IS NULL")
public class StudentProgressionProjection extends AuditableEntity {

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "student_id", nullable = false)
  private StudentProfile student;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "programme_enrolment_id", nullable = false)
  private StudentProgrammeEnrolment programmeEnrolment;

  @Column(name = "from_stage", nullable = false)
  private int fromStage;

  @Column(name = "allowed_stage", nullable = false)
  private int allowedStage;

  @Column(name = "decision_code", nullable = false, length = 50)
  private String decisionCode;

  @Column(name = "progression_allowed", nullable = false)
  private boolean progressionAllowed;

  @Column(name = "source_decision_id", nullable = false)
  private UUID sourceDecisionId;

  @Column(name = "source_version", nullable = false)
  private long sourceVersion;

  @Column(name = "decided_at", nullable = false)
  private Instant decidedAt;

  protected StudentProgressionProjection() {}

  public StudentProgressionProjection(
      StudentProfile student,
      StudentProgrammeEnrolment programmeEnrolment,
      int fromStage,
      int allowedStage,
      String decisionCode,
      boolean progressionAllowed,
      UUID sourceDecisionId,
      long sourceVersion,
      Instant decidedAt) {
    this.student = java.util.Objects.requireNonNull(student);
    this.programmeEnrolment = java.util.Objects.requireNonNull(programmeEnrolment);
    this.sourceDecisionId = java.util.Objects.requireNonNull(sourceDecisionId);
    update(fromStage, allowedStage, decisionCode, progressionAllowed, sourceVersion, decidedAt);
  }

  public void update(
      int fromStage,
      int allowedStage,
      String decisionCode,
      boolean progressionAllowed,
      long sourceVersion,
      Instant decidedAt) {
    if (sourceVersion < this.sourceVersion) {
      throw new IllegalStateException(
          "A stale progression projection cannot replace a newer version.");
    }
    if (fromStage < 1 || allowedStage < 1) {
      throw new IllegalArgumentException("Progression stages must be positive.");
    }
    this.fromStage = fromStage;
    this.allowedStage = allowedStage;
    this.decisionCode = requireText(decisionCode, "Progression decision code");
    this.progressionAllowed = progressionAllowed;
    this.sourceVersion = sourceVersion;
    this.decidedAt = java.util.Objects.requireNonNull(decidedAt);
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

  public int getFromStage() {
    return fromStage;
  }

  public int getAllowedStage() {
    return allowedStage;
  }

  public String getDecisionCode() {
    return decisionCode;
  }

  public boolean isProgressionAllowed() {
    return progressionAllowed;
  }

  public UUID getSourceDecisionId() {
    return sourceDecisionId;
  }

  public long getSourceVersion() {
    return sourceVersion;
  }

  public Instant getDecidedAt() {
    return decidedAt;
  }
}
