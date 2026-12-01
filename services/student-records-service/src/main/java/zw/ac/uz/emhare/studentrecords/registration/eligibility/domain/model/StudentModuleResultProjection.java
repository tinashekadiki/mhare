package zw.ac.uz.emhare.studentrecords.registration.eligibility.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.envers.Audited;
import zw.ac.uz.emhare.common.persistence.AuditableEntity;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentProfile;

/**
 * A versioned Assessment-owned result fact used for registration prerequisites. @author Tinashe K
 */
@Audited
@Entity
@Table(name = "student_module_result_projections")
@SQLRestriction("deleted_at IS NULL")
public class StudentModuleResultProjection extends AuditableEntity {

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "student_id", nullable = false)
  private StudentProfile student;

  @Column(name = "module_id", nullable = false)
  private UUID moduleId;

  @Column(name = "curriculum_module_id")
  private UUID curriculumModuleId;

  @Column(name = "module_code", nullable = false, length = 50)
  private String moduleCode;

  @Column(precision = 5, scale = 2)
  private BigDecimal mark;

  @Column(nullable = false)
  private boolean passed;

  @Column(name = "source_result_id", nullable = false)
  private UUID sourceResultId;

  @Column(name = "source_version", nullable = false)
  private long sourceVersion;

  @Column(name = "superseded_by_source_result_id")
  private UUID supersededBySourceResultId;

  @Column(name = "superseded_at")
  private Instant supersededAt;

  @Column(name = "published_at", nullable = false)
  private Instant publishedAt;

  protected StudentModuleResultProjection() {}

  public StudentModuleResultProjection(
      StudentProfile student,
      UUID moduleId,
      UUID curriculumModuleId,
      String moduleCode,
      BigDecimal mark,
      boolean passed,
      UUID sourceResultId,
      long sourceVersion,
      Instant publishedAt) {
    this.student = java.util.Objects.requireNonNull(student);
    this.moduleId = java.util.Objects.requireNonNull(moduleId);
    this.sourceResultId = java.util.Objects.requireNonNull(sourceResultId);
    this.curriculumModuleId = curriculumModuleId;
    update(moduleCode, mark, passed, sourceVersion, publishedAt);
  }

  public void update(
      String moduleCode, BigDecimal mark, boolean passed, long sourceVersion, Instant publishedAt) {
    if (sourceVersion < this.sourceVersion) {
      throw new IllegalStateException("A stale result projection cannot replace a newer version.");
    }
    if (mark != null && (mark.signum() < 0 || mark.compareTo(BigDecimal.valueOf(100)) > 0)) {
      throw new IllegalArgumentException("Result mark must be between 0 and 100.");
    }
    this.moduleCode = requireText(moduleCode, "Module code");
    this.mark = mark;
    this.passed = passed;
    this.sourceVersion = sourceVersion;
    this.publishedAt = java.util.Objects.requireNonNull(publishedAt);
  }

  public void supersede(UUID newerSourceResultId, Instant supersededAt) {
    if (supersededBySourceResultId != null) {
      if (supersededBySourceResultId.equals(newerSourceResultId)) return;
      throw new IllegalStateException("A result projection already has a different successor.");
    }
    if (sourceResultId.equals(newerSourceResultId)) {
      throw new IllegalArgumentException("A result projection cannot supersede itself.");
    }
    this.supersededBySourceResultId = java.util.Objects.requireNonNull(newerSourceResultId);
    this.supersededAt = java.util.Objects.requireNonNull(supersededAt);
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

  public UUID getModuleId() {
    return moduleId;
  }

  public UUID getCurriculumModuleId() {
    return curriculumModuleId;
  }

  public String getModuleCode() {
    return moduleCode;
  }

  public BigDecimal getMark() {
    return mark;
  }

  public boolean isPassed() {
    return passed;
  }

  public UUID getSourceResultId() {
    return sourceResultId;
  }

  public long getSourceVersion() {
    return sourceVersion;
  }

  public Instant getPublishedAt() {
    return publishedAt;
  }

  public UUID getSupersededBySourceResultId() {
    return supersededBySourceResultId;
  }

  public Instant getSupersededAt() {
    return supersededAt;
  }
}
