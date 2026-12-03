package zw.ac.uz.emhare.academicsetup.domain.model;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.*;
import org.hibernate.envers.Audited;
import org.hibernate.type.SqlTypes;
import zw.ac.uz.emhare.common.persistence.MakerCheckerEntity;

/**
 * @author Tinashe K
 */
@Audited
@Entity
@Table(name = "module_offering_policies")
@SQLRestriction("deleted_at IS NULL")
public class ModuleOfferingPolicy extends MakerCheckerEntity {
  public enum Status {
    DRAFT,
    ACTIVE,
    RETIRED
  }

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "academic_period_id")
  private AcademicPeriod academicPeriod;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "curriculum_module_id")
  private CurriculumModule curriculumModule;

  @Column(name = "capacity_limit")
  private Integer capacityLimit;

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "timetable_slots_json", nullable = false, columnDefinition = "jsonb")
  private String timetableSlotsJson;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 20)
  private Status status;

  @Column(nullable = false, length = 1000)
  private String reason;

  @Column(name = "approved_by_user_id")
  private UUID approvedByUserId;

  @Column(name = "approved_at")
  private Instant approvedAt;

  protected ModuleOfferingPolicy() {}

  public ModuleOfferingPolicy(
      AcademicPeriod period,
      CurriculumModule module,
      Integer capacity,
      String slots,
      String reason) {
    if (capacity != null && capacity < 1)
      throw new IllegalArgumentException("Capacity must be positive.");
    this.academicPeriod = period;
    this.curriculumModule = module;
    this.capacityLimit = capacity;
    this.timetableSlotsJson = slots == null || slots.isBlank() ? "[]" : slots.trim();
    if (reason == null || reason.isBlank())
      throw new IllegalArgumentException("Offering policy reason is required.");
    this.reason = reason.trim();
    this.status = Status.DRAFT;
  }

  public void activate(UUID actor, Instant at, long expectedVersion) {
    if (getVersion() != expectedVersion)
      throw new IllegalStateException(
          "Module offering policy was changed by another user. Refresh before retrying.");
    if (status != Status.DRAFT)
      throw new IllegalStateException("Only a draft Module offering policy can be activated.");
    if (!recordDecisionIfAllowed("approval", actor, getCreatedByUserId()))
      throw new IllegalStateException(
          "The Module offering policy creator cannot approve the same policy.");
    approvedByUserId = actor;
    approvedAt = java.util.Objects.requireNonNull(at);
    status = Status.ACTIVE;
  }

  public AcademicPeriod getAcademicPeriod() {
    return academicPeriod;
  }

  public CurriculumModule getCurriculumModule() {
    return curriculumModule;
  }

  public Integer getCapacityLimit() {
    return capacityLimit;
  }

  public String getTimetableSlotsJson() {
    return timetableSlotsJson;
  }

  public Status getStatus() {
    return status;
  }

  public String getReason() {
    return reason;
  }

  public UUID getApprovedByUserId() {
    return approvedByUserId;
  }

  public Instant getApprovedAt() {
    return approvedAt;
  }
}
