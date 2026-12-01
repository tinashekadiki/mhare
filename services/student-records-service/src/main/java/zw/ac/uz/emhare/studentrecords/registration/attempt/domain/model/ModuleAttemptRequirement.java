package zw.ac.uz.emhare.studentrecords.registration.attempt.domain.model;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.envers.Audited;
import zw.ac.uz.emhare.common.persistence.AuditableEntity;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.*;
import zw.ac.uz.emhare.studentrecords.registration.domain.model.RegistrationSession;

/**
 * @author Tinashe K
 */
@Audited
@Entity
@Table(name = "module_attempt_requirements")
@SQLRestriction("deleted_at IS NULL")
public class ModuleAttemptRequirement extends AuditableEntity {
  public enum Type {
    CARRY,
    REPEAT
  }

  public enum Status {
    REQUIRED,
    FULFILLED,
    WAIVED
  }

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "student_id")
  private StudentProfile student;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "programme_enrolment_id")
  private StudentProgrammeEnrolment programmeEnrolment;

  @Column(name = "academic_period_id", nullable = false)
  private UUID academicPeriodId;

  @Column(name = "curriculum_module_id", nullable = false)
  private UUID curriculumModuleId;

  @Column(name = "module_id", nullable = false)
  private UUID moduleId;

  @Column(name = "module_code", nullable = false, length = 50)
  private String moduleCode;

  @Column(name = "module_name", nullable = false, length = 200)
  private String moduleName;

  @Column(name = "credit_value", nullable = false, precision = 8, scale = 2)
  private BigDecimal creditValue;

  @Enumerated(EnumType.STRING)
  @Column(name = "requirement_type", nullable = false, length = 20)
  private Type requirementType;

  @Column(name = "source_result_id", nullable = false)
  private UUID sourceResultId;

  @Column(name = "source_decision_id")
  private UUID sourceDecisionId;

  @Column(name = "source_version", nullable = false)
  private long sourceVersion;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 20)
  private Status status;

  @Column(name = "projected_at", nullable = false)
  private Instant projectedAt;

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "fulfilled_registration_session_id")
  private RegistrationSession fulfilledRegistrationSession;

  @Column(name = "fulfilled_at")
  private Instant fulfilledAt;

  protected ModuleAttemptRequirement() {}

  public ModuleAttemptRequirement(
      StudentProfile student,
      StudentProgrammeEnrolment enrolment,
      UUID academicPeriodId,
      UUID curriculumModuleId,
      UUID moduleId,
      String moduleCode,
      String moduleName,
      BigDecimal creditValue,
      Type type,
      UUID sourceResultId,
      UUID sourceDecisionId,
      long sourceVersion,
      Instant projectedAt) {
    if (student == null
        || enrolment == null
        || !enrolment.getStudent().getId().equals(student.getId()))
      throw new IllegalArgumentException("Module attempt enrolment must belong to the student.");
    if (moduleCode == null
        || moduleCode.isBlank()
        || moduleName == null
        || moduleName.isBlank()
        || creditValue == null
        || creditValue.signum() <= 0)
      throw new IllegalArgumentException("Complete Module attempt details are required.");
    this.student = student;
    this.programmeEnrolment = enrolment;
    this.academicPeriodId = academicPeriodId;
    this.curriculumModuleId = curriculumModuleId;
    this.moduleId = moduleId;
    this.moduleCode = moduleCode.trim();
    this.moduleName = moduleName.trim();
    this.creditValue = creditValue;
    this.requirementType = type;
    this.sourceResultId = sourceResultId;
    this.sourceDecisionId = sourceDecisionId;
    this.sourceVersion = sourceVersion;
    this.projectedAt = projectedAt;
    this.status = Status.REQUIRED;
  }

  public void fulfill(RegistrationSession registration, Instant at) {
    if (status != Status.REQUIRED)
      throw new IllegalStateException("Only a required Module attempt can be fulfilled.");
    status = Status.FULFILLED;
    fulfilledRegistrationSession = registration;
    fulfilledAt = at;
  }

  public UUID getCurriculumModuleId() {
    return curriculumModuleId;
  }

  public UUID getModuleId() {
    return moduleId;
  }

  public String getModuleCode() {
    return moduleCode;
  }

  public Type getRequirementType() {
    return requirementType;
  }

  public Status getStatus() {
    return status;
  }
}
