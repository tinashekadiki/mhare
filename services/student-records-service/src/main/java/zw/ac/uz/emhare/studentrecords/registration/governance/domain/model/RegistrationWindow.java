package zw.ac.uz.emhare.studentrecords.registration.governance.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.envers.Audited;
import org.hibernate.type.SqlTypes;
import zw.ac.uz.emhare.common.persistence.MakerCheckerEntity;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentType;

/** A governed registration timing and limit policy. @author Tinashe K */
@Audited
@Entity
@Table(name = "registration_windows")
@SQLRestriction("deleted_at IS NULL")
public class RegistrationWindow extends MakerCheckerEntity {

  @Column(nullable = false, length = 80)
  private String code;

  @Column(nullable = false, length = 200)
  private String name;

  @Column(name = "academic_period_id", nullable = false)
  private UUID academicPeriodId;

  @Enumerated(EnumType.STRING)
  @Column(name = "window_type", nullable = false, length = 20)
  private RegistrationWindowType windowType;

  @Column(name = "opens_at", nullable = false)
  private Instant opensAt;

  @Column(name = "closes_at", nullable = false)
  private Instant closesAt;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 20)
  private RegistrationWindowStatus status;

  @Column(name = "programme_level_id")
  private UUID programmeLevelId;

  @Column(name = "academic_unit_id")
  private UUID academicUnitId;

  @Column(name = "programme_id")
  private UUID programmeId;

  @Enumerated(EnumType.STRING)
  @Column(name = "student_type_code", length = 30)
  private StudentType studentType;

  @Column(name = "study_stage")
  private Integer studyStage;

  @Column(name = "minimum_module_count")
  private Integer minimumModuleCount;

  @Column(name = "maximum_module_count")
  private Integer maximumModuleCount;

  @Column(name = "minimum_credits", precision = 8, scale = 2)
  private BigDecimal minimumCredits;

  @Column(name = "maximum_credits", precision = 8, scale = 2)
  private BigDecimal maximumCredits;

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "rule_configuration_json", nullable = false, columnDefinition = "jsonb")
  private String ruleConfigurationJson;

  @Column(name = "requested_by_user_id", nullable = false)
  private UUID requestedByUserId;

  @Column(name = "requested_at", nullable = false)
  private Instant requestedAt;

  @Column(name = "approved_by_user_id")
  private UUID approvedByUserId;

  @Column(name = "approved_at")
  private Instant approvedAt;

  @Column(name = "approval_reason", length = 1000)
  private String approvalReason;

  @Column(name = "retired_by_user_id")
  private UUID retiredByUserId;

  @Column(name = "retired_at")
  private Instant retiredAt;

  @Column(name = "retirement_reason", length = 1000)
  private String retirementReason;

  protected RegistrationWindow() {}

  public RegistrationWindow(
      String code,
      String name,
      UUID academicPeriodId,
      RegistrationWindowType windowType,
      Instant opensAt,
      Instant closesAt,
      UUID programmeLevelId,
      UUID academicUnitId,
      UUID programmeId,
      StudentType studentType,
      Integer studyStage,
      Integer minimumModuleCount,
      Integer maximumModuleCount,
      BigDecimal minimumCredits,
      BigDecimal maximumCredits,
      String ruleConfigurationJson,
      UUID requestedByUserId,
      Instant requestedAt) {
    this.code = requiredText(code, "Window code").toUpperCase(java.util.Locale.ROOT);
    this.name = requiredText(name, "Window name");
    this.academicPeriodId = java.util.Objects.requireNonNull(academicPeriodId);
    this.windowType = java.util.Objects.requireNonNull(windowType);
    if (opensAt == null || closesAt == null || !closesAt.isAfter(opensAt)) {
      throw new IllegalArgumentException(
          "Registration window closing time must follow opening time.");
    }
    requireLimits(minimumModuleCount, maximumModuleCount, minimumCredits, maximumCredits);
    if (studyStage != null && studyStage < 1) {
      throw new IllegalArgumentException("Study stage must be positive when supplied.");
    }
    this.opensAt = opensAt;
    this.closesAt = closesAt;
    this.status = RegistrationWindowStatus.DRAFT;
    this.programmeLevelId = programmeLevelId;
    this.academicUnitId = academicUnitId;
    this.programmeId = programmeId;
    this.studentType = studentType;
    this.studyStage = studyStage;
    this.minimumModuleCount = minimumModuleCount;
    this.maximumModuleCount = maximumModuleCount;
    this.minimumCredits = minimumCredits;
    this.maximumCredits = maximumCredits;
    this.ruleConfigurationJson =
        ruleConfigurationJson == null || ruleConfigurationJson.isBlank()
            ? "{}"
            : ruleConfigurationJson.trim();
    this.requestedByUserId = java.util.Objects.requireNonNull(requestedByUserId);
    this.requestedAt = java.util.Objects.requireNonNull(requestedAt);
  }

  public void activate(UUID actorUserId, String reason, Instant now) {
    if (status != RegistrationWindowStatus.DRAFT) {
      throw new IllegalStateException("Only a draft registration window can be activated.");
    }
    if (!recordDecisionIfAllowed("approval", actorUserId, requestedByUserId)) {
      throw new IllegalStateException("The window requester cannot approve the same window.");
    }
    approvedByUserId = java.util.Objects.requireNonNull(actorUserId);
    approvedAt = java.util.Objects.requireNonNull(now);
    approvalReason = requiredText(reason, "Approval reason");
    status = RegistrationWindowStatus.ACTIVE;
  }

  public void retire(UUID actorUserId, String reason, Instant now) {
    if (status != RegistrationWindowStatus.ACTIVE) {
      throw new IllegalStateException("Only an active registration window can be retired.");
    }
    retiredByUserId = java.util.Objects.requireNonNull(actorUserId);
    retiredAt = java.util.Objects.requireNonNull(now);
    retirementReason = requiredText(reason, "Retirement reason");
    status = RegistrationWindowStatus.RETIRED;
  }

  public boolean appliesTo(RegistrationWindowContext context) {
    return academicPeriodId.equals(context.academicPeriodId())
        && (programmeLevelId == null || programmeLevelId.equals(context.programmeLevelId()))
        && (academicUnitId == null || academicUnitId.equals(context.academicUnitId()))
        && (programmeId == null || programmeId.equals(context.programmeId()))
        && (studentType == null || studentType == context.studentType())
        && (studyStage == null || studyStage == context.studyStage());
  }

  public boolean isOpenAt(Instant now) {
    return status == RegistrationWindowStatus.ACTIVE
        && !now.isBefore(opensAt)
        && now.isBefore(closesAt);
  }

  public int specificity() {
    int specificity = 0;
    if (programmeLevelId != null) specificity++;
    if (academicUnitId != null) specificity++;
    if (programmeId != null) specificity++;
    if (studentType != null) specificity++;
    if (studyStage != null) specificity++;
    return specificity;
  }

  public void validateLimits(int moduleCount, BigDecimal totalCredits) {
    if (minimumModuleCount != null && moduleCount < minimumModuleCount) {
      throw new IllegalStateException(
          "Registration requires at least " + minimumModuleCount + " Modules.");
    }
    if (maximumModuleCount != null && moduleCount > maximumModuleCount) {
      throw new IllegalStateException(
          "Registration allows at most " + maximumModuleCount + " Modules.");
    }
    if (minimumCredits != null && totalCredits.compareTo(minimumCredits) < 0) {
      throw new IllegalStateException(
          "Registration requires at least "
              + minimumCredits.stripTrailingZeros().toPlainString()
              + " credits.");
    }
    if (maximumCredits != null && totalCredits.compareTo(maximumCredits) > 0) {
      throw new IllegalStateException(
          "Registration allows at most "
              + maximumCredits.stripTrailingZeros().toPlainString()
              + " credits.");
    }
  }

  private static void requireLimits(
      Integer minimumModules,
      Integer maximumModules,
      BigDecimal minimumCredits,
      BigDecimal maximumCredits) {
    if ((minimumModules != null && minimumModules < 0)
        || (maximumModules != null && maximumModules < 1)
        || (minimumModules != null && maximumModules != null && maximumModules < minimumModules)) {
      throw new IllegalArgumentException("Registration Module limits are invalid.");
    }
    if ((minimumCredits != null && minimumCredits.signum() < 0)
        || (maximumCredits != null && maximumCredits.signum() <= 0)
        || (minimumCredits != null
            && maximumCredits != null
            && maximumCredits.compareTo(minimumCredits) < 0)) {
      throw new IllegalArgumentException("Registration credit limits are invalid.");
    }
  }

  private static String requiredText(String value, String label) {
    if (value == null || value.isBlank()) {
      throw new IllegalArgumentException(label + " is required.");
    }
    return value.trim();
  }

  public String getCode() {
    return code;
  }

  public String getName() {
    return name;
  }

  public UUID getAcademicPeriodId() {
    return academicPeriodId;
  }

  public RegistrationWindowType getWindowType() {
    return windowType;
  }

  public Instant getOpensAt() {
    return opensAt;
  }

  public Instant getClosesAt() {
    return closesAt;
  }

  public RegistrationWindowStatus getStatus() {
    return status;
  }

  public UUID getProgrammeLevelId() {
    return programmeLevelId;
  }

  public UUID getAcademicUnitId() {
    return academicUnitId;
  }

  public UUID getProgrammeId() {
    return programmeId;
  }

  public StudentType getStudentType() {
    return studentType;
  }

  public Integer getStudyStage() {
    return studyStage;
  }

  public Integer getMinimumModuleCount() {
    return minimumModuleCount;
  }

  public Integer getMaximumModuleCount() {
    return maximumModuleCount;
  }

  public BigDecimal getMinimumCredits() {
    return minimumCredits;
  }

  public BigDecimal getMaximumCredits() {
    return maximumCredits;
  }

  public String getRuleConfigurationJson() {
    return ruleConfigurationJson;
  }

  public UUID getRequestedByUserId() {
    return requestedByUserId;
  }

  public Instant getRequestedAt() {
    return requestedAt;
  }

  public UUID getApprovedByUserId() {
    return approvedByUserId;
  }

  public Instant getApprovedAt() {
    return approvedAt;
  }

  public String getApprovalReason() {
    return approvalReason;
  }

  public UUID getRetiredByUserId() {
    return retiredByUserId;
  }

  public Instant getRetiredAt() {
    return retiredAt;
  }

  public String getRetirementReason() {
    return retirementReason;
  }
}
