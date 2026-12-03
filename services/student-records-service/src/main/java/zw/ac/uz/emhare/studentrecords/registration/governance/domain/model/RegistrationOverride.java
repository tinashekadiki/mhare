package zw.ac.uz.emhare.studentrecords.registration.governance.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.envers.Audited;
import org.hibernate.type.SqlTypes;
import zw.ac.uz.emhare.common.persistence.MakerCheckerEntity;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentProfile;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentProgrammeEnrolment;

/** A scoped, time-bound and independently approved registration-rule bypass. @author Tinashe K */
@Audited
@Entity
@Table(name = "registration_overrides")
@SQLRestriction("deleted_at IS NULL")
public class RegistrationOverride extends MakerCheckerEntity {

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "student_id", nullable = false)
  private StudentProfile student;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "programme_enrolment_id", nullable = false)
  private StudentProgrammeEnrolment programmeEnrolment;

  @Column(name = "academic_period_id", nullable = false)
  private UUID academicPeriodId;

  @Column(name = "rule_code", nullable = false, length = 80)
  private String ruleCode;

  @Column(name = "module_id")
  private UUID moduleId;

  @Enumerated(EnumType.STRING)
  @Column(name = "scope_type", nullable = false, length = 30)
  private RegistrationOverrideScopeType scopeType;

  @Column(name = "scope_id")
  private UUID scopeId;

  @Column(name = "valid_from", nullable = false)
  private Instant validFrom;

  @Column(name = "valid_until", nullable = false)
  private Instant validUntil;

  @Column(name = "maximum_uses", nullable = false)
  private int maximumUses;

  @Column(name = "consumed_uses", nullable = false)
  private int consumedUses;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 20)
  private RegistrationOverrideStatus status;

  @Column(name = "request_reason", nullable = false, length = 1000)
  private String requestReason;

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "evidence_json", nullable = false, columnDefinition = "jsonb")
  private String evidenceJson;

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

  @Column(name = "last_consumed_at")
  private Instant lastConsumedAt;

  @Column(name = "last_consumed_by_user_id")
  private UUID lastConsumedByUserId;

  protected RegistrationOverride() {}

  public RegistrationOverride(
      StudentProfile student,
      StudentProgrammeEnrolment programmeEnrolment,
      UUID academicPeriodId,
      String ruleCode,
      UUID moduleId,
      RegistrationOverrideScopeType scopeType,
      UUID scopeId,
      Instant validFrom,
      Instant validUntil,
      int maximumUses,
      String requestReason,
      String evidenceJson,
      UUID requestedByUserId,
      Instant requestedAt) {
    if (student == null
        || programmeEnrolment == null
        || !programmeEnrolment.getStudent().getId().equals(student.getId())) {
      throw new IllegalArgumentException(
          "Override programme enrolment must belong to the student.");
    }
    if (validFrom == null || validUntil == null || !validUntil.isAfter(validFrom)) {
      throw new IllegalArgumentException("Override expiry must follow its effective time.");
    }
    if (maximumUses < 1) {
      throw new IllegalArgumentException("Override maximum uses must be positive.");
    }
    requireScope(scopeType, scopeId, moduleId);
    this.student = student;
    this.programmeEnrolment = programmeEnrolment;
    this.academicPeriodId = java.util.Objects.requireNonNull(academicPeriodId);
    this.ruleCode = requiredText(ruleCode, "Rule code").toUpperCase(Locale.ROOT);
    this.moduleId = moduleId;
    this.scopeType = scopeType;
    this.scopeId = scopeId;
    this.validFrom = validFrom;
    this.validUntil = validUntil;
    this.maximumUses = maximumUses;
    this.status = RegistrationOverrideStatus.REQUESTED;
    this.requestReason = requiredText(requestReason, "Override request reason");
    this.evidenceJson = evidenceJson == null || evidenceJson.isBlank() ? "{}" : evidenceJson.trim();
    this.requestedByUserId = java.util.Objects.requireNonNull(requestedByUserId);
    this.requestedAt = java.util.Objects.requireNonNull(requestedAt);
  }

  public void approve(UUID actorUserId, String reason, Instant now) {
    requireRequested();
    if (!recordDecisionIfAllowed("decision", actorUserId, requestedByUserId)) {
      throw new IllegalStateException("The override requester cannot approve the same override.");
    }
    status = RegistrationOverrideStatus.APPROVED;
    decidedByUserId = java.util.Objects.requireNonNull(actorUserId);
    decidedAt = java.util.Objects.requireNonNull(now);
    decisionReason = requiredText(reason, "Override approval reason");
  }

  public void reject(UUID actorUserId, String reason, Instant now) {
    requireRequested();
    if (!recordDecisionIfAllowed("decision", actorUserId, requestedByUserId)) {
      throw new IllegalStateException("The override requester cannot reject the same override.");
    }
    status = RegistrationOverrideStatus.REJECTED;
    decidedByUserId = java.util.Objects.requireNonNull(actorUserId);
    decidedAt = java.util.Objects.requireNonNull(now);
    decisionReason = requiredText(reason, "Override rejection reason");
  }

  public void consume(
      String requiredRuleCode, UUID requiredModuleId, UUID actorUserId, Instant now) {
    if (!isUsableFor(requiredRuleCode, requiredModuleId, now)) {
      throw new IllegalStateException(
          "The registration override is expired, exhausted, or has the wrong scope.");
    }
    consumedUses++;
    lastConsumedAt = now;
    lastConsumedByUserId = java.util.Objects.requireNonNull(actorUserId);
    if (consumedUses == maximumUses) {
      status = RegistrationOverrideStatus.CONSUMED;
    }
  }

  public boolean isUsableFor(String requiredRuleCode, UUID requiredModuleId, Instant now) {
    if (status != RegistrationOverrideStatus.APPROVED
        || now.isBefore(validFrom)
        || !now.isBefore(validUntil)
        || consumedUses >= maximumUses
        || !ruleCode.equalsIgnoreCase(requiredRuleCode)) {
      return false;
    }
    return switch (scopeType) {
      case REGISTRATION -> requiredModuleId == null;
      case MODULE -> moduleId != null && moduleId.equals(requiredModuleId);
      case RULE -> scopeId != null;
    };
  }

  public void markExpired(Instant now) {
    if (status == RegistrationOverrideStatus.APPROVED && !now.isBefore(validUntil)) {
      status = RegistrationOverrideStatus.EXPIRED;
    }
  }

  private void requireRequested() {
    if (status != RegistrationOverrideStatus.REQUESTED) {
      throw new IllegalStateException("Only a requested registration override can be decided.");
    }
  }

  private static void requireScope(
      RegistrationOverrideScopeType scopeType, UUID scopeId, UUID moduleId) {
    if (scopeType == null
        || (scopeType == RegistrationOverrideScopeType.REGISTRATION && scopeId != null)
        || (scopeType != RegistrationOverrideScopeType.REGISTRATION && scopeId == null)
        || (scopeType == RegistrationOverrideScopeType.MODULE
            && (moduleId == null || !moduleId.equals(scopeId)))) {
      throw new IllegalArgumentException("Registration override scope is invalid.");
    }
  }

  private static String requiredText(String value, String label) {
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

  public String getRuleCode() {
    return ruleCode;
  }

  public UUID getModuleId() {
    return moduleId;
  }

  public RegistrationOverrideScopeType getScopeType() {
    return scopeType;
  }

  public UUID getScopeId() {
    return scopeId;
  }

  public Instant getValidFrom() {
    return validFrom;
  }

  public Instant getValidUntil() {
    return validUntil;
  }

  public int getMaximumUses() {
    return maximumUses;
  }

  public int getConsumedUses() {
    return consumedUses;
  }

  public RegistrationOverrideStatus getStatus() {
    return status;
  }

  public String getRequestReason() {
    return requestReason;
  }

  public String getEvidenceJson() {
    return evidenceJson;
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

  public Instant getLastConsumedAt() {
    return lastConsumedAt;
  }

  public UUID getLastConsumedByUserId() {
    return lastConsumedByUserId;
  }
}
