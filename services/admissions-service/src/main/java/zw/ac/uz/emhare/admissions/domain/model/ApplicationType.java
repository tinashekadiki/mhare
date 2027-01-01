package zw.ac.uz.emhare.admissions.domain.model;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.envers.Audited;
import zw.ac.uz.emhare.admissions.application.*;
import zw.ac.uz.emhare.common.persistence.AuditableEntity;

@Audited
@Entity
@SQLRestriction("deleted_at IS NULL")
@Table(
    name = "application_types",
    uniqueConstraints = @UniqueConstraint(name = "uk_application_types_code", columnNames = "code"))
public class ApplicationType extends AuditableEntity {

  @Column(nullable = false, length = 50)
  private String code;

  @Column(nullable = false, length = 150)
  private String name;

  @Column(name = "requires_employment_history", nullable = false)
  private boolean requiresEmploymentHistory;

  @Column(name = "requires_referees", nullable = false)
  private boolean requiresReferees;

  @Column(name = "is_active", nullable = false)
  private boolean active;

  @Column(name = "archived_at")
  private Instant archivedAt;

  @Column(name = "archived_by_user_id")
  private UUID archivedByUserId;

  public String getRegisterStatus() {
    return isArchived() ? "ARCHIVED" : active ? "ACTIVE" : "INACTIVE";
  }

  public boolean isArchived() {
    return archivedAt != null;
  }

  public void requireCurrent() {
    if (isArchived()) throw new IllegalStateException("Archived application types are read-only.");
  }

  public void archive(UUID actor, Instant now) {
    active = false;
    archivedAt = now;
    archivedByUserId = actor;
  }

  @Column(name = "finance_fee_structure_id")
  private UUID financeFeeStructureId;

  @Column(name = "finance_fee_structure_code", length = 50)
  private String financeFeeStructureCode;

  @Column(name = "finance_fee_structure_name", length = 160)
  private String financeFeeStructureName;

  @Column(name = "fee_policy_status", nullable = false, length = 30)
  private String feePolicyStatus = "UNCONFIGURED";

  @Column(name = "fee_free_reason", length = 1000)
  private String feeFreeReason;

  @Column(name = "fee_policy_decided_by_user_id")
  private UUID feePolicyDecidedByUserId;

  @Column(name = "fee_policy_decided_at")
  private Instant feePolicyDecidedAt;

  @Column(name = "research_only", nullable = false)
  private boolean researchOnly;

  @Column(name = "reference_letter_required", nullable = false)
  private boolean referenceLetterRequired;

  @OneToMany(mappedBy = "applicationType", cascade = CascadeType.PERSIST)
  private List<ApplicationTypeProgrammeRule> programmeRules = new ArrayList<>();

  // Make child-only edits participate in the route's optimistic version check.
  @Column(name = "route_revision", nullable = false)
  private long routeRevision;

  public ProgrammeScope programmeScope() {
    return ProgrammeScope.from(programmeRules);
  }

  public void replaceProgrammeScope(ProgrammeScope requested, UUID actor) {
    routeRevision++;
    if (requested == null) return; // An older client may only edit explicit mappings.
    var targets = requested.targets();
    var existing = programmeScope().targets();
    for (var rule : programmeRules) {
      if (!rule.isDeleted() && !targets.get(rule.kind()).contains(rule.targetId())) {
        rule.markDeleted(actor);
      }
    }
    targets.forEach(
        (kind, ids) -> {
          var additions = new LinkedHashSet<>(ids);
          additions.removeAll(existing.get(kind));
          additions.forEach(
              id -> programmeRules.add(new ApplicationTypeProgrammeRule(this, kind, id)));
        });
  }

  public boolean isReferenceLetterRequired() {
    return referenceLetterRequired;
  }

  public void setReferenceLetterRequired(boolean required) {
    this.referenceLetterRequired = required;
  }

  public boolean supportsEntryTypes() {
    return !researchOnly
        && ("UG".equalsIgnoreCase(code)
            || code.toUpperCase(java.util.Locale.ROOT).startsWith("UNDERGRAD")
            || name.toUpperCase(java.util.Locale.ROOT).startsWith("UNDERGRAD"));
  }

  public boolean isResearchOnly() {
    return researchOnly;
  }

  public void setResearchOnly(boolean researchOnly) {
    this.researchOnly = researchOnly;
  }

  protected ApplicationType() {}

  public ApplicationType(
      String code, String name, boolean requiresEmploymentHistory, boolean requiresReferees) {
    this(code, name, requiresEmploymentHistory, requiresReferees, true);
  }

  public ApplicationType(
      String code,
      String name,
      boolean requiresEmploymentHistory,
      boolean requiresReferees,
      boolean active) {
    this.code = requiredText(code, "Application type code").toUpperCase(Locale.ROOT);
    this.name = requiredText(name, "Application type name");
    this.requiresEmploymentHistory = requiresEmploymentHistory;
    this.requiresReferees = requiresReferees;
    this.active = active;
  }

  public String getCode() {
    return code;
  }

  public String getName() {
    return name;
  }

  public boolean requiresEmploymentHistory() {
    return requiresEmploymentHistory;
  }

  public boolean requiresReferees() {
    return requiresReferees;
  }

  public boolean isActive() {
    return active;
  }

  public UUID getFinanceFeeStructureId() {
    return financeFeeStructureId;
  }

  public String getFinanceFeeStructureCode() {
    return financeFeeStructureCode;
  }

  public String getFinanceFeeStructureName() {
    return financeFeeStructureName;
  }

  public String getFeePolicyStatus() {
    return feePolicyStatus;
  }

  public String getFeeFreeReason() {
    return feeFreeReason;
  }

  public UUID getFeePolicyDecidedByUserId() {
    return feePolicyDecidedByUserId;
  }

  public Instant getFeePolicyDecidedAt() {
    return feePolicyDecidedAt;
  }

  public void update(
      String name,
      boolean requiresEmploymentHistory,
      boolean requiresReferees,
      boolean active,
      UUID financeFeeStructureId,
      String financeFeeStructureCode,
      String financeFeeStructureName,
      long expectedVersion) {
    requireVersion(expectedVersion);
    this.name = requiredText(name, "Application type name");
    this.requiresEmploymentHistory = requiresEmploymentHistory;
    this.requiresReferees = requiresReferees;
    this.active = active;
    // Editing the name or sections does not revoke an existing exemption.
    if (financeFeeStructureId != null || !"FEE_FREE".equals(feePolicyStatus)) {
      associateFeeStructure(
          financeFeeStructureId, financeFeeStructureCode, financeFeeStructureName);
    }
  }

  public void associateFeeStructure(
      UUID financeFeeStructureId, String financeFeeStructureCode, String financeFeeStructureName) {
    if (financeFeeStructureId == null) {
      this.financeFeeStructureId = null;
      this.financeFeeStructureCode = null;
      this.financeFeeStructureName = null;
      this.feePolicyStatus = "UNCONFIGURED";
      this.feeFreeReason = null;
      return;
    }
    this.financeFeeStructureId = financeFeeStructureId;
    this.financeFeeStructureCode =
        requiredText(financeFeeStructureCode, "Fee structure code").toUpperCase(Locale.ROOT);
    this.financeFeeStructureName = requiredText(financeFeeStructureName, "Fee structure name");
    this.feePolicyStatus = "FEE_STRUCTURE";
    this.feeFreeReason = null;
    this.feePolicyDecidedByUserId = null;
    this.feePolicyDecidedAt = null;
  }

  public void recordFeeFreeDecision(UUID actorUserId, String reason, Instant decidedAt) {
    String normalizedReason = requiredText(reason, "Fee-free decision reason");
    if (normalizedReason.length() < 10) {
      throw new IllegalArgumentException(
          "Fee-free decision reason must contain at least 10 characters.");
    }
    financeFeeStructureId = null;
    financeFeeStructureCode = null;
    financeFeeStructureName = null;
    feePolicyStatus = "FEE_FREE";
    feeFreeReason = normalizedReason;
    feePolicyDecidedByUserId =
        java.util.Objects.requireNonNull(actorUserId, "Fee decision actor is required.");
    feePolicyDecidedAt =
        java.util.Objects.requireNonNull(decidedAt, "Fee decision time is required.");
  }

  /**
   * Rejects a stale edit. Call before changing the route: a flush during the same change raises the
   * persisted version, so comparing afterwards rejects the caller's own edit.
   */
  public void requireVersion(long expectedVersion) {
    requireCurrent();
    if (getVersion() != expectedVersion) {
      throw new IllegalStateException(
          "Application type was changed by another user. Refresh before retrying.");
    }
  }

  public void setActive(boolean active) {
    this.active = active;
  }

  private static String requiredText(String value, String label) {
    if (value == null || value.isBlank()) {
      throw new IllegalArgumentException(label + " is required.");
    }
    return value.trim();
  }
}
