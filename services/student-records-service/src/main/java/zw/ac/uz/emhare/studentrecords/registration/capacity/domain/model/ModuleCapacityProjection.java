package zw.ac.uz.emhare.studentrecords.registration.capacity.domain.model;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.envers.Audited;
import zw.ac.uz.emhare.common.persistence.AuditableEntity;

/**
 * @author Tinashe K
 */
@Audited
@Entity
@Table(name = "module_capacity_projections")
@SQLRestriction("deleted_at IS NULL")
public class ModuleCapacityProjection extends AuditableEntity {
  @Column(name = "academic_period_id", nullable = false)
  private UUID academicPeriodId;

  @Column(name = "curriculum_module_id", nullable = false)
  private UUID curriculumModuleId;

  @Column(name = "module_id", nullable = false)
  private UUID moduleId;

  @Column(name = "capacity_limit", nullable = false)
  private int capacityLimit;

  @Column(name = "source_service", nullable = false, length = 80)
  private String sourceService;

  @Column(name = "source_version", nullable = false)
  private long sourceVersion;

  @Column(name = "projected_at", nullable = false)
  private Instant projectedAt;

  protected ModuleCapacityProjection() {}

  public ModuleCapacityProjection(
      UUID periodId,
      UUID curriculumId,
      UUID moduleId,
      int limit,
      String source,
      long sourceVersion,
      Instant at) {
    this.academicPeriodId = java.util.Objects.requireNonNull(periodId);
    this.curriculumModuleId = java.util.Objects.requireNonNull(curriculumId);
    this.moduleId = java.util.Objects.requireNonNull(moduleId);
    update(limit, source, sourceVersion, at);
  }

  public void update(int limit, String source, long sourceVersion, Instant at) {
    if (limit < 1) throw new IllegalArgumentException("Module capacity must be positive.");
    if (source == null || source.isBlank())
      throw new IllegalArgumentException("Capacity source service is required.");
    if (sourceVersion < this.sourceVersion)
      throw new IllegalStateException(
          "A stale capacity projection cannot replace a newer version.");
    this.capacityLimit = limit;
    this.sourceService = source.trim();
    this.sourceVersion = sourceVersion;
    this.projectedAt = java.util.Objects.requireNonNull(at);
  }

  public UUID getAcademicPeriodId() {
    return academicPeriodId;
  }

  public UUID getCurriculumModuleId() {
    return curriculumModuleId;
  }

  public UUID getModuleId() {
    return moduleId;
  }

  public int getCapacityLimit() {
    return capacityLimit;
  }

  public String getSourceService() {
    return sourceService;
  }

  public long getSourceVersion() {
    return sourceVersion;
  }

  public Instant getProjectedAt() {
    return projectedAt;
  }
}
