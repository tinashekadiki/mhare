package zw.ac.uz.emhare.studentrecords.registration.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.envers.Audited;
import zw.ac.uz.emhare.common.persistence.AuditableEntity;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentProfile;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentProgrammeEnrolment;
import zw.ac.uz.emhare.studentrecords.registration.*;
import zw.ac.uz.emhare.studentrecords.registration.AcademicRegistrationCatalogueClient.RegistrationCatalogue;
import zw.ac.uz.emhare.studentrecords.registration.governance.domain.model.RegistrationOverride;
import zw.ac.uz.emhare.studentrecords.registration.governance.domain.model.RegistrationWindow;

/**
 * @author Tinashe K
 */
@Audited
@Entity
@Table(name = "registration_sessions")
@SQLRestriction("deleted_at IS NULL")
public class RegistrationSession extends AuditableEntity {

  @Column(name = "registration_number", nullable = false, length = 50)
  private String registrationNumber;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "student_id", nullable = false)
  private StudentProfile student;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "programme_enrolment_id", nullable = false)
  private StudentProgrammeEnrolment programmeEnrolment;

  @Column(name = "academic_period_id", nullable = false)
  private UUID academicPeriodId;

  @Column(name = "academic_period_code", nullable = false, length = 50)
  private String academicPeriodCode;

  @Column(name = "academic_period_name", nullable = false, length = 150)
  private String academicPeriodName;

  @Column(name = "academic_period_starts_on", nullable = false)
  private LocalDate academicPeriodStartsOn;

  @Column(name = "academic_period_ends_on", nullable = false)
  private LocalDate academicPeriodEndsOn;

  @Column(name = "programme_version_id", nullable = false)
  private UUID programmeVersionId;

  @Column(name = "programme_period_number", nullable = false)
  private int programmePeriodNumber;

  @Column(name = "owning_academic_unit_id", nullable = false)
  private UUID owningAcademicUnitId;

  @Column(name = "owning_academic_unit_code", nullable = false, length = 80)
  private String owningAcademicUnitCode;

  @Column(name = "owning_academic_unit_name", nullable = false, length = 200)
  private String owningAcademicUnitName;

  @Column(name = "programme_level_id", nullable = false)
  private UUID programmeLevelId;

  @Column(name = "programme_level_code", nullable = false, length = 80)
  private String programmeLevelCode;

  @Column(name = "programme_level_name", nullable = false, length = 200)
  private String programmeLevelName;

  @Enumerated(EnumType.STRING)
  @Column(name = "registration_type", nullable = false, length = 20)
  private RegistrationType registrationType;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 30)
  private RegistrationStatus status;

  @Column(name = "status_reason", nullable = false, length = 1000)
  private String statusReason;

  @Column(name = "initiated_at", nullable = false)
  private Instant initiatedAt;

  @Column(name = "submitted_at")
  private Instant submittedAt;

  @Column(name = "academic_approved_by_user_id")
  private UUID academicApprovedByUserId;

  @Column(name = "academic_approved_at")
  private Instant academicApprovedAt;

  @Column(name = "confirmed_by_user_id")
  private UUID confirmedByUserId;

  @Column(name = "confirmed_at")
  private Instant confirmedAt;

  @Column(name = "automatically_confirmed", nullable = false)
  private boolean automaticallyConfirmed;

  @Column(name = "registration_window_id")
  private UUID registrationWindowId;

  @Column(name = "registration_window_code", length = 80)
  private String registrationWindowCode;

  @Column(name = "registration_window_type", length = 20)
  private String registrationWindowType;

  @Column(name = "registration_window_opens_at")
  private Instant registrationWindowOpensAt;

  @Column(name = "registration_window_closes_at")
  private Instant registrationWindowClosesAt;

  @Column(name = "window_override_id")
  private UUID windowOverrideId;

  @Column(name = "completion_policy_checked_at")
  private Instant completionPolicyCheckedAt;

  @Column(name = "late_registration", nullable = false)
  private boolean lateRegistration;

  @org.hibernate.annotations.JdbcTypeCode(org.hibernate.type.SqlTypes.JSON)
  @Column(name = "eligibility_evidence_json", nullable = false, columnDefinition = "jsonb")
  private String eligibilityEvidenceJson = "{}";

  @Column(name = "eligibility_checked_at")
  private Instant eligibilityCheckedAt;

  @Column(name = "financial_clearance_request_sequence", nullable = false)
  private int financialClearanceRequestSequence;

  @Column(name = "financial_clearance_requested_at")
  private Instant financialClearanceRequestedAt;

  @Column(name = "rejected_by_user_id")
  private UUID rejectedByUserId;

  @Column(name = "rejected_at")
  private Instant rejectedAt;

  protected RegistrationSession() {}

  public RegistrationSession(
      String registrationNumber,
      StudentProfile student,
      StudentProgrammeEnrolment programmeEnrolment,
      RegistrationCatalogue catalogue,
      RegistrationType registrationType,
      Instant initiatedAt) {
    this.registrationNumber = requireText(registrationNumber, "Registration number");
    this.student = student;
    this.programmeEnrolment = programmeEnrolment;
    this.academicPeriodId = catalogue.academicPeriodId();
    this.academicPeriodCode = requireText(catalogue.academicPeriodCode(), "Academic period code");
    this.academicPeriodName = requireText(catalogue.academicPeriodName(), "Academic period name");
    this.academicPeriodStartsOn = catalogue.academicPeriodStartsOn();
    this.academicPeriodEndsOn = catalogue.academicPeriodEndsOn();
    this.programmeVersionId = catalogue.programmeVersionId();
    this.programmePeriodNumber = catalogue.periodNumber();
    this.owningAcademicUnitId = catalogue.owningAcademicUnitId();
    this.owningAcademicUnitCode =
        requireText(catalogue.owningAcademicUnitCode(), "Owning academic unit code");
    this.owningAcademicUnitName =
        requireText(catalogue.owningAcademicUnitName(), "Owning academic unit name");
    this.programmeLevelId = catalogue.programmeLevelId();
    this.programmeLevelCode = requireText(catalogue.programmeLevelCode(), "Programme level code");
    this.programmeLevelName = requireText(catalogue.programmeLevelName(), "Programme level name");
    this.registrationType = registrationType;
    this.status = RegistrationStatus.DRAFT;
    this.statusReason = "Registration initiated from the approved curriculum.";
    this.initiatedAt = initiatedAt;
  }

  public RegistrationStatus complete(
      UUID actorUserId, String reason, Instant now, long expectedVersion) {
    requireCompletable(expectedVersion);
    String completionReason = requireText(reason, "Completion reason");
    if (actorUserId == null || now == null) {
      throw new IllegalArgumentException("Completion actor and timestamp are required.");
    }
    RegistrationStatus previous = status;
    status = RegistrationStatus.CONFIRMED;
    statusReason = completionReason;
    if (submittedAt == null) submittedAt = now;
    // Preserve historical approval evidence without inventing an academic staff decision.
    automaticallyConfirmed = true;
    confirmedByUserId = actorUserId;
    confirmedAt = now;
    return previous;
  }

  public void recordRegistrationPolicy(
      RegistrationWindow window,
      RegistrationOverride override,
      boolean late,
      Instant completionCheckedAt) {
    if ((window == null) == (override == null)) {
      throw new IllegalArgumentException(
          "Registration policy requires exactly one open window or approved override.");
    }
    if (window == null) {
      registrationWindowId = null;
      registrationWindowCode = null;
      registrationWindowType = null;
      registrationWindowOpensAt = null;
      registrationWindowClosesAt = null;
      windowOverrideId = override.getId();
    } else {
      registrationWindowId = window.getId();
      registrationWindowCode = window.getCode();
      registrationWindowType = window.getWindowType().name();
      registrationWindowOpensAt = window.getOpensAt();
      registrationWindowClosesAt = window.getClosesAt();
      windowOverrideId = null;
    }
    lateRegistration = late;
    completionPolicyCheckedAt = completionCheckedAt;
  }

  public void recordEligibilityEvidence(String evidenceJson, Instant checkedAt) {
    if (evidenceJson == null || evidenceJson.isBlank() || checkedAt == null) {
      throw new IllegalArgumentException("Eligibility evidence and check time are required.");
    }
    eligibilityEvidenceJson = evidenceJson.trim();
    eligibilityCheckedAt = checkedAt;
  }

  public int requestFinancialClearance(Instant requestedAt) {
    if (status == RegistrationStatus.CONFIRMED
        || status == RegistrationStatus.REJECTED
        || status == RegistrationStatus.CANCELLED) {
      throw new IllegalStateException(
          "Financial clearance can only be refreshed for a pending registration.");
    }
    Instant validatedRequestedAt = java.util.Objects.requireNonNull(requestedAt);
    financialClearanceRequestSequence++;
    financialClearanceRequestedAt = validatedRequestedAt;
    return financialClearanceRequestSequence;
  }

  public void requireCompletable(long expectedVersion) {
    requireVersion(expectedVersion);
    if (status != RegistrationStatus.DRAFT
        && status != RegistrationStatus.SUBMITTED
        && status != RegistrationStatus.ACADEMIC_APPROVED) {
      throw new IllegalStateException("Only a draft or pending registration can be completed.");
    }
  }

  public RegistrationStatus reject(
      UUID actorUserId, String reason, Instant now, long expectedVersion) {
    requireVersion(expectedVersion);
    if (status != RegistrationStatus.SUBMITTED && status != RegistrationStatus.ACADEMIC_APPROVED) {
      throw new IllegalStateException(
          "Only a submitted or academically approved registration can be rejected.");
    }
    String rejectionReason = requireText(reason, "Rejection reason");
    if (actorUserId == null || now == null) {
      throw new IllegalArgumentException("Rejection actor and timestamp are required.");
    }
    RegistrationStatus previous = status;
    status = RegistrationStatus.REJECTED;
    statusReason = rejectionReason;
    rejectedByUserId = actorUserId;
    rejectedAt = now;
    return previous;
  }

  private void requireVersion(long expectedVersion) {
    if (getVersion() != expectedVersion) {
      throw new IllegalStateException(
          "Registration was changed by another user. Refresh before retrying.");
    }
  }

  private static String requireText(String value, String label) {
    if (value == null || value.isBlank())
      throw new IllegalArgumentException(label + " is required.");
    return value.trim();
  }

  public String getRegistrationNumber() {
    return registrationNumber;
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

  public String getAcademicPeriodCode() {
    return academicPeriodCode;
  }

  public String getAcademicPeriodName() {
    return academicPeriodName;
  }

  public LocalDate getAcademicPeriodStartsOn() {
    return academicPeriodStartsOn;
  }

  public LocalDate getAcademicPeriodEndsOn() {
    return academicPeriodEndsOn;
  }

  public UUID getProgrammeVersionId() {
    return programmeVersionId;
  }

  public int getProgrammePeriodNumber() {
    return programmePeriodNumber;
  }

  public UUID getOwningAcademicUnitId() {
    return owningAcademicUnitId;
  }

  public String getOwningAcademicUnitCode() {
    return owningAcademicUnitCode;
  }

  public String getOwningAcademicUnitName() {
    return owningAcademicUnitName;
  }

  public UUID getProgrammeLevelId() {
    return programmeLevelId;
  }

  public String getProgrammeLevelCode() {
    return programmeLevelCode;
  }

  public String getProgrammeLevelName() {
    return programmeLevelName;
  }

  public RegistrationType getRegistrationType() {
    return registrationType;
  }

  public RegistrationStatus getStatus() {
    return status;
  }

  public String getStatusReason() {
    return statusReason;
  }

  public Instant getInitiatedAt() {
    return initiatedAt;
  }

  public Instant getSubmittedAt() {
    return submittedAt;
  }

  public UUID getAcademicApprovedByUserId() {
    return academicApprovedByUserId;
  }

  public Instant getAcademicApprovedAt() {
    return academicApprovedAt;
  }

  public UUID getConfirmedByUserId() {
    return confirmedByUserId;
  }

  public Instant getConfirmedAt() {
    return confirmedAt;
  }

  public boolean isAutomaticallyConfirmed() {
    return automaticallyConfirmed;
  }

  public UUID getRegistrationWindowId() {
    return registrationWindowId;
  }

  public String getRegistrationWindowCode() {
    return registrationWindowCode;
  }

  public String getRegistrationWindowType() {
    return registrationWindowType;
  }

  public Instant getRegistrationWindowOpensAt() {
    return registrationWindowOpensAt;
  }

  public Instant getRegistrationWindowClosesAt() {
    return registrationWindowClosesAt;
  }

  public UUID getWindowOverrideId() {
    return windowOverrideId;
  }

  public Instant getCompletionPolicyCheckedAt() {
    return completionPolicyCheckedAt;
  }

  public boolean isLateRegistration() {
    return lateRegistration;
  }

  public String getEligibilityEvidenceJson() {
    return eligibilityEvidenceJson;
  }

  public Instant getEligibilityCheckedAt() {
    return eligibilityCheckedAt;
  }

  public static UUID clearanceRequestId(UUID registrationId, int sequence) {
    String identity = "financial-clearance-requested:v1:" + registrationId + ":" + sequence;
    return UUID.nameUUIDFromBytes(identity.getBytes(java.nio.charset.StandardCharsets.UTF_8));
  }

  public int getFinancialClearanceRequestSequence() {
    return financialClearanceRequestSequence;
  }

  public Instant getFinancialClearanceRequestedAt() {
    return financialClearanceRequestedAt;
  }
}
