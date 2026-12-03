package zw.ac.uz.emhare.academicsetup.domain.model;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.envers.Audited;
import zw.ac.uz.emhare.common.persistence.MakerCheckerEntity;

/**
 * @author Tinashe K
 */
@Audited
@Entity
@Table(name = "curriculum_module_requirements")
@SQLRestriction("deleted_at IS NULL")
public class CurriculumModuleRequirement extends MakerCheckerEntity {
  public enum Type {
    PREREQUISITE,
    COREQUISITE
  }

  public enum Status {
    DRAFT,
    ACTIVE,
    RETIRED
  }

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "curriculum_module_id")
  private CurriculumModule curriculumModule;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "required_curriculum_module_id")
  private CurriculumModule requiredCurriculumModule;

  @Enumerated(EnumType.STRING)
  @Column(name = "requirement_type", nullable = false, length = 20)
  private Type requirementType;

  @Column(name = "minimum_mark", precision = 5, scale = 2)
  private BigDecimal minimumMark;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 20)
  private Status status;

  @Column(nullable = false, length = 1000)
  private String reason;

  @Column(name = "approved_by_user_id")
  private UUID approvedByUserId;

  @Column(name = "approved_at")
  private Instant approvedAt;

  protected CurriculumModuleRequirement() {}

  public CurriculumModuleRequirement(
      CurriculumModule module,
      CurriculumModule required,
      Type type,
      BigDecimal mark,
      String reason) {
    if (module == null || required == null || module.getId().equals(required.getId()))
      throw new IllegalArgumentException(
          "A Module requirement must reference another curriculum Module.");
    if (!module.getProgrammeVersion().getId().equals(required.getProgrammeVersion().getId()))
      throw new IllegalArgumentException(
          "Module requirements must stay within one programme version.");
    if (mark != null && (mark.signum() < 0 || mark.compareTo(BigDecimal.valueOf(100)) > 0))
      throw new IllegalArgumentException("Minimum mark must be between 0 and 100.");
    this.curriculumModule = module;
    this.requiredCurriculumModule = required;
    this.requirementType = type;
    this.minimumMark = mark;
    this.reason = required(reason);
    this.status = Status.DRAFT;
  }

  public void activate(UUID actor, Instant at, long expectedVersion) {
    if (getVersion() != expectedVersion)
      throw new IllegalStateException(
          "Module requirement was changed by another user. Refresh before retrying.");
    if (status != Status.DRAFT)
      throw new IllegalStateException("Only a draft Module requirement can be activated.");
    if (!recordDecisionIfAllowed("approval", actor, getCreatedByUserId()))
      throw new IllegalStateException(
          "The Module requirement creator cannot approve the same rule.");
    approvedByUserId = actor;
    approvedAt = java.util.Objects.requireNonNull(at);
    status = Status.ACTIVE;
  }

  private static String required(String value) {
    if (value == null || value.isBlank())
      throw new IllegalArgumentException("Requirement reason is required.");
    return value.trim();
  }

  public CurriculumModule getCurriculumModule() {
    return curriculumModule;
  }

  public CurriculumModule getRequiredCurriculumModule() {
    return requiredCurriculumModule;
  }

  public Type getRequirementType() {
    return requirementType;
  }

  public BigDecimal getMinimumMark() {
    return minimumMark;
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
