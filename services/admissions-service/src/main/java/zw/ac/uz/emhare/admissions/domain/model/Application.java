package zw.ac.uz.emhare.admissions.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.envers.Audited;
import zw.ac.uz.emhare.admissions.application.*;
import zw.ac.uz.emhare.common.persistence.AuditableEntity;

@Audited
@Entity
@SQLRestriction("deleted_at IS NULL")
@Table(
    name = "applications",
    uniqueConstraints =
        @UniqueConstraint(
            name = "uk_applications_application_number",
            columnNames = "application_number"))
public class Application extends AuditableEntity {

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "admission_cycle_id")
  private AdmissionCycle admissionCycle;

  @Column(name = "withdrawal_requested_at")
  private Instant withdrawalRequestedAt;

  @Column(name = "withdrawal_requested_by_user_id")
  private UUID withdrawalRequestedByUserId;

  @Column(name = "withdrawal_request_reason", length = 1000)
  private String withdrawalRequestReason;

  @Column(name = "withdrawn_at")
  private Instant withdrawnAt;

  @Column(name = "withdrawn_by_user_id")
  private UUID withdrawnByUserId;

  public Instant getWithdrawalRequestedAt() {
    return withdrawalRequestedAt;
  }

  public String getWithdrawalRequestReason() {
    return withdrawalRequestReason;
  }

  public Instant getWithdrawnAt() {
    return withdrawnAt;
  }

  public boolean requestWithdrawal(UUID owner, String reason, Instant at) {
    if (!applicant.getUserId().equals(owner))
      throw new org.springframework.security.access.AccessDeniedException(
          "This application belongs to another applicant.");
    String requestReason = withdrawalReason(reason);
    if (withdrawalRequestedAt != null) {
      if (requestReason.equals(withdrawalRequestReason)) return false;
      throw new IllegalStateException("A withdrawal request has already been recorded.");
    }
    if (status == ApplicationStatus.CONVERTED || status == ApplicationStatus.WITHDRAWN)
      throw new IllegalStateException("This application is already closed.");
    withdrawalRequestedByUserId = owner;
    withdrawalRequestReason = requestReason;
    withdrawalRequestedAt = at;
    return true;
  }

  public boolean recordWithdrawal(UUID actor, String authority, Instant at) {
    String reason = withdrawalReason(authority);
    if (status == ApplicationStatus.WITHDRAWN) {
      if (actor.equals(withdrawnByUserId) && reason.equals(statusReason)) return false;
      throw new IllegalStateException("The original withdrawal decision is preserved.");
    }
    if (status == ApplicationStatus.CONVERTED)
      throw new IllegalStateException("Registry owns withdrawal after student conversion.");
    status = ApplicationStatus.WITHDRAWN;
    statusReason = reason;
    withdrawnByUserId = actor;
    withdrawnAt = at;
    return true;
  }

  private String withdrawalReason(String value) {
    if (value == null || value.trim().length() < 10 || value.trim().length() > 1000)
      throw new IllegalArgumentException("Record a withdrawal reason of 10 to 1,000 characters.");
    return value.trim();
  }

  @Column(name = "intake_id", nullable = false)
  private UUID intakeId;

  @Column(name = "intake_code", nullable = false, length = 50)
  private String intakeCode;

  @Column(name = "intake_name", nullable = false, length = 180)
  private String intakeName;

  @Column(name = "intake_starts_on", nullable = false)
  private LocalDate intakeStartsOn;

  @Column(name = "intake_ends_on", nullable = false)
  private LocalDate intakeEndsOn;

  @Column(name = "intake_academic_year_id")
  private UUID intakeAcademicYearId;

  @Column(name = "maximum_programme_choices", nullable = false)
  private int maximumProgrammeChoices;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "applicant_id", nullable = false)
  private Applicant applicant;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "application_type_id", nullable = false)
  private ApplicationType applicationType;

  @Column(name = "research_case", updatable = false, nullable = false)
  private boolean researchCase;

  @Column(name = "reference_letter_required", nullable = false)
  private boolean referenceLetterRequired;

  public boolean isReferenceLetterRequired() {
    return referenceLetterRequired;
  }

  public boolean isResearchCase() {
    return researchCase;
  }

  @Column(name = "application_number", nullable = false, length = 50)
  private String applicationNumber;

  @Column(name = "official_first_name", nullable = false, length = 100)
  private String officialFirstName;

  @Column(name = "official_middle_names", length = 150)
  private String officialMiddleNames;

  @Column(name = "official_last_name", nullable = false, length = 100)
  private String officialLastName;

  @Column(name = "submitted_at")
  private Instant submittedAt;

  @Column(name = "payment_required", nullable = false)
  private boolean paymentRequired;

  @Embedded private ApplicationFeePolicySnapshot applicationFeePolicySnapshot;

  @Column(name = "payment_confirmed_at")
  private Instant paymentConfirmedAt;

  @Column(name = "payment_override_by_user_id")
  private UUID paymentOverrideByUserId;

  @Column(name = "payment_override_reason", length = 500)
  private String paymentOverrideReason;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 30)
  private ApplicationStatus status;

  @Column(name = "status_reason", length = 1000)
  private String statusReason;

  @Column(name = "sections_complete", nullable = false)
  private boolean sectionsComplete;

  @Column(name = "declaration_accepted_at")
  private Instant declarationAcceptedAt;

  @Column(name = "declaration_accepted_by_user_id")
  private UUID declarationAcceptedByUserId;

  @Column(name = "declaration_version", length = 50)
  private String declarationVersion;

  @Column(name = "professional_achievements_declared_none", nullable = false)
  private boolean professionalAchievementsDeclaredNone;

  @Column(name = "verified_by_user_id")
  private UUID verifiedByUserId;

  @Column(name = "verified_at")
  private Instant verifiedAt;

  @Column(name = "calculated_total_points", precision = 8, scale = 2)
  private BigDecimal calculatedTotalPoints;

  @Column(name = "points_calculated_at")
  private Instant pointsCalculatedAt;

  @Column(name = "legacy_statu_id")
  private Long legacyStatuId;

  protected Application() {}

  public Application(
      AdmissionCycle admissionCycle,
      Applicant applicant,
      ApplicationType applicationType,
      String applicationNumber,
      boolean paymentRequired) {
    this.admissionCycle = admissionCycle;
    this.intakeId = admissionCycle.getIntakeId();
    this.intakeAcademicYearId = admissionCycle.getAcademicYearId();
    this.intakeCode = admissionCycle.getCode();
    this.intakeName = admissionCycle.getName();
    this.intakeStartsOn =
        admissionCycle.getOpensAt().atZone(java.time.ZoneOffset.UTC).toLocalDate();
    this.intakeEndsOn = admissionCycle.getClosesAt().atZone(java.time.ZoneOffset.UTC).toLocalDate();
    this.maximumProgrammeChoices = admissionCycle.getMaximumProgrammeChoices();
    this.applicant = applicant;
    this.applicationType = applicationType;
    this.researchCase = applicationType.isResearchOnly();
    this.referenceLetterRequired = applicationType.isReferenceLetterRequired();
    this.applicationNumber = applicationNumber;
    snapshotOfficialName(applicant);
    this.paymentRequired = paymentRequired;
    this.applicationFeePolicySnapshot = ApplicationFeePolicySnapshot.legacyUnsnapshotted();
    this.status = ApplicationStatus.DRAFT;
    this.sectionsComplete = false;
  }

  public Application(
      UUID intakeId,
      String intakeCode,
      String intakeName,
      LocalDate intakeStartsOn,
      LocalDate intakeEndsOn,
      int maximumProgrammeChoices,
      Applicant applicant,
      ApplicationType applicationType,
      String applicationNumber,
      boolean paymentRequired) {
    if (intakeId == null
        || intakeCode == null
        || intakeCode.isBlank()
        || intakeName == null
        || intakeName.isBlank()
        || intakeStartsOn == null
        || intakeEndsOn == null
        || intakeEndsOn.isBefore(intakeStartsOn)
        || maximumProgrammeChoices < 1) {
      throw new IllegalArgumentException("A valid Academic Setup intake snapshot is required.");
    }
    this.intakeId = intakeId;
    this.intakeCode = intakeCode.trim();
    this.intakeName = intakeName.trim();
    this.intakeStartsOn = intakeStartsOn;
    this.intakeEndsOn = intakeEndsOn;
    this.maximumProgrammeChoices = maximumProgrammeChoices;
    this.applicant = applicant;
    this.applicationType = applicationType;
    this.researchCase = applicationType.isResearchOnly();
    this.referenceLetterRequired = applicationType.isReferenceLetterRequired();
    this.applicationNumber = applicationNumber;
    snapshotOfficialName(applicant);
    this.paymentRequired = paymentRequired;
    this.applicationFeePolicySnapshot = ApplicationFeePolicySnapshot.legacyUnsnapshotted();
    this.status = ApplicationStatus.DRAFT;
    this.sectionsComplete = false;
  }

  public Application(
      UUID intakeId,
      String intakeCode,
      String intakeName,
      LocalDate intakeStartsOn,
      LocalDate intakeEndsOn,
      int maximumProgrammeChoices,
      Applicant applicant,
      ApplicationType applicationType,
      String applicationNumber,
      ApplicationFeePolicySnapshot applicationFeePolicySnapshot) {
    if (intakeId == null
        || intakeCode == null
        || intakeCode.isBlank()
        || intakeName == null
        || intakeName.isBlank()
        || intakeStartsOn == null
        || intakeEndsOn == null
        || intakeEndsOn.isBefore(intakeStartsOn)
        || maximumProgrammeChoices < 1) {
      throw new IllegalArgumentException("A valid Academic Setup intake snapshot is required.");
    }
    this.intakeId = intakeId;
    this.intakeCode = intakeCode.trim();
    this.intakeName = intakeName.trim();
    this.intakeStartsOn = intakeStartsOn;
    this.intakeEndsOn = intakeEndsOn;
    this.maximumProgrammeChoices = maximumProgrammeChoices;
    this.applicant = applicant;
    this.applicationType = applicationType;
    this.researchCase = applicationType.isResearchOnly();
    this.referenceLetterRequired = applicationType.isReferenceLetterRequired();
    this.applicationNumber = applicationNumber;
    snapshotOfficialName(applicant);
    this.applicationFeePolicySnapshot =
        java.util.Objects.requireNonNull(
            applicationFeePolicySnapshot, "Application fee-policy snapshot is required.");
    this.paymentRequired = applicationFeePolicySnapshot.requiresPayment();
    this.status = ApplicationStatus.DRAFT;
    this.sectionsComplete = false;
  }

  public void submit(String reason) {
    if (status != ApplicationStatus.DRAFT) {
      throw new IllegalStateException("Only a draft application can be submitted.");
    }
    submittedAt = Instant.now();
    statusReason = reason;
    status = ApplicationStatus.SUBMITTED;
  }

  public void recordCalculatedPoints(BigDecimal totalPoints, Instant calculatedAt) {
    if (totalPoints == null || calculatedAt == null) {
      throw new IllegalArgumentException("Calculated points and calculation time are required.");
    }
    calculatedTotalPoints = totalPoints;
    pointsCalculatedAt = calculatedAt;
  }

  public void returnToDraft(String reason) {
    if (status != ApplicationStatus.SUBMITTED && status != ApplicationStatus.UNDER_REVIEW) {
      throw new IllegalStateException(
          "Only a submitted application or an application under review can return to draft.");
    }
    if (reason == null || reason.trim().length() < 10) {
      throw new IllegalArgumentException(
          "A correction reason of at least 10 characters is required.");
    }
    reopenDraft(reason);
  }

  public void moveToIntake(
      ApplicationIntakeMovement movement,
      UUID academicYear,
      String code,
      String name,
      LocalDate starts,
      LocalDate ends,
      int maximumChoices) {
    if (!intakeId.equals(movement.origin()) || !ApplicationIntakeMovement.permits(status))
      throw new IllegalStateException("The source case has changed.");
    intakeId = movement.destination();
    intakeAcademicYearId = academicYear;
    intakeCode = code;
    intakeName = name;
    intakeStartsOn = starts;
    intakeEndsOn = ends;
    maximumProgrammeChoices = maximumChoices;
    admissionCycle = null;
    sectionsComplete = false;
    reopenDraft(movement.reason());
  }

  public void reopenForApprovedCorrection(AdmissionDecisionCorrection correction) {
    if (!"APPLIED".equals(correction.state())
        || correction.originalStatus() != status
        || correction.applicationVersion() != getVersion()
        || status == ApplicationStatus.CONVERTED)
      throw new IllegalStateException("Refresh this case and review the current decision.");
    reopenDraft(correction.decisionReason());
  }

  private void reopenDraft(String reason) {
    status = ApplicationStatus.DRAFT;
    statusReason = reason.trim();
    submittedAt = null;
    verifiedByUserId = null;
    verifiedAt = null;
    calculatedTotalPoints = null;
    pointsCalculatedAt = null;
    invalidateDeclaration();
  }

  public boolean confirmPayment(Instant confirmedAt) {
    if (!paymentRequired) {
      throw new IllegalStateException("This application does not require an application fee.");
    }
    if (paymentConfirmedAt != null) {
      return false;
    }
    paymentConfirmedAt = confirmedAt;
    return true;
  }

  public void overridePayment(UUID actorUserId, String reason) {
    if (!paymentRequired) {
      throw new IllegalStateException("This application does not require an application fee.");
    }
    if (paymentOverrideByUserId != null) {
      throw new IllegalStateException("Application fee has already been waived.");
    }
    if (reason == null || reason.isBlank()) {
      throw new IllegalArgumentException("A payment waiver reason is required.");
    }
    paymentOverrideByUserId = actorUserId;
    paymentOverrideReason = reason.trim();
  }

  public void moveToUnderReview(UUID verifiedByUserId, String reason) {
    if (status != ApplicationStatus.SUBMITTED) {
      throw new IllegalStateException("Only a submitted application can enter review.");
    }
    if (!canEnterReview()) {
      throw new IllegalStateException("Application fee must be confirmed or waived before review.");
    }
    this.verifiedByUserId = verifiedByUserId;
    this.verifiedAt = Instant.now();
    this.statusReason = reason;
    this.status = ApplicationStatus.UNDER_REVIEW;
  }

  public boolean permitsEligibilityEvaluation() {
    return switch (status) {
      case UNDER_REVIEW, ELIGIBLE, NOT_ELIGIBLE -> true;
      default -> false;
    };
  }

  public void applyEvaluationOutcome(boolean anyEligible, boolean allEvaluated, String reason) {
    if (!permitsEligibilityEvaluation()) {
      throw new IllegalStateException(
          "Only an application under review can receive evaluation outcomes.");
    }
    status =
        anyEligible
            ? ApplicationStatus.ELIGIBLE
            : allEvaluated ? ApplicationStatus.NOT_ELIGIBLE : ApplicationStatus.UNDER_REVIEW;
    statusReason = reason;
  }

  public boolean permitsUndecidedChoiceChange() {
    return switch (status) {
      case UNDER_REVIEW, ELIGIBLE, NOT_ELIGIBLE, UNDER_ACADEMIC_REVIEW -> true;
      default -> false;
    };
  }

  public void returnForChoiceChecks(String reason) {
    if (!permitsUndecidedChoiceChange())
      throw new IllegalStateException("Only confirmed, undecided applications can change choices.");
    status = ApplicationStatus.UNDER_REVIEW;
    statusReason = reason;
  }

  public void enterAcademicReview(String reason) {
    if (!permitsEligibilityEvaluation() || !canEnterReview()) {
      throw new IllegalStateException("Only a verified application can enter academic review.");
    }
    status = ApplicationStatus.UNDER_ACADEMIC_REVIEW;
    statusReason = reason;
  }

  /** Stages in which Admissions may assign a programme (ADR-0034). */
  public boolean permitsProgrammeAssignment() {
    return switch (status) {
      case SUBMITTED,
              PAYMENT_PENDING,
              UNDER_REVIEW,
              INCOMPLETE,
              ELIGIBLE,
              NOT_ELIGIBLE,
              UNDER_ACADEMIC_REVIEW,
              REJECTED ->
          true;
      default -> false;
    };
  }

  /** Whether an assigned programme can enter faculty selection immediately. */
  public boolean readyForAssignedProgrammeReview() {
    return verifiedAt != null
        && canEnterReview()
        && switch (status) {
          case UNDER_REVIEW, ELIGIBLE, NOT_ELIGIBLE, UNDER_ACADEMIC_REVIEW, REJECTED -> true;
          default -> false;
        };
  }

  /** A programme rejection can be reversed during faculty selection or after final rejection. */
  public boolean permitsRejectionReversal() {
    return readyForAssignedProgrammeReview()
        && (status == ApplicationStatus.UNDER_ACADEMIC_REVIEW
            || status == ApplicationStatus.REJECTED);
  }

  public void enterAssignedProgrammeReview(String reason) {
    if (!readyForAssignedProgrammeReview()) {
      throw new IllegalStateException(
          "Only a verified application can reopen faculty selection for a programme.");
    }
    status = ApplicationStatus.UNDER_ACADEMIC_REVIEW;
    statusReason = reason;
  }

  public void recordChoiceDecision(DecisionOutcome decision, String reason) {
    if (status != ApplicationStatus.UNDER_ACADEMIC_REVIEW) {
      throw new IllegalStateException(
          "Only an application under academic review can receive an admission decision.");
    }
    status =
        decision == DecisionOutcome.ADMIT ? ApplicationStatus.ADMITTED : ApplicationStatus.REJECTED;
    statusReason = reason;
  }

  public void continueAfterChoiceRejection(String reason) {
    if (status != ApplicationStatus.UNDER_ACADEMIC_REVIEW) {
      throw new IllegalStateException(
          "Only an application under academic review can continue to another choice.");
    }
    statusReason = reason;
  }

  public void rejectAfterAllChoices(String reason) {
    if (status != ApplicationStatus.UNDER_ACADEMIC_REVIEW
        && status != ApplicationStatus.UNDER_REVIEW
        && status != ApplicationStatus.NOT_ELIGIBLE) {
      throw new IllegalStateException("The application is not awaiting a final rejection.");
    }
    status = ApplicationStatus.REJECTED;
    statusReason = reason;
  }

  public void markOffered(String reason) {
    if (status != ApplicationStatus.ADMITTED) {
      throw new IllegalStateException("Only an admitted application can receive an offer.");
    }
    status = ApplicationStatus.OFFERED;
    statusReason = reason;
  }

  public void recordOfferResponse(OfferResponseType response, String reason) {
    if (status != ApplicationStatus.OFFERED) {
      throw new IllegalStateException("Only an offered application can record an offer response.");
    }
    status =
        response == OfferResponseType.ACCEPTED
            ? ApplicationStatus.ACCEPTED
            : ApplicationStatus.DECLINED;
    statusReason = reason;
  }

  public void reopenAfterOfferClosed(String reason) {
    if (status != ApplicationStatus.OFFERED) {
      throw new IllegalStateException("Only an offered application can return to admitted status.");
    }
    status = ApplicationStatus.ADMITTED;
    statusReason = reason;
  }

  public void markConverted(String reason) {
    if (status != ApplicationStatus.ACCEPTED) {
      throw new IllegalStateException(
          "Only an accepted application can be converted to a student.");
    }
    status = ApplicationStatus.CONVERTED;
    statusReason = reason;
  }

  public boolean canEnterReview() {
    return !paymentRequired || paymentConfirmedAt != null || paymentOverrideByUserId != null;
  }

  public boolean canSubmit() {
    return status == ApplicationStatus.DRAFT && sectionsComplete;
  }

  public void recordSectionCompleteness(boolean complete) {
    if (status != ApplicationStatus.DRAFT) {
      return;
    }
    sectionsComplete = complete;
  }

  public void recordProfessionalAchievementsDeclaredNone(boolean declaredNone) {
    professionalAchievementsDeclaredNone = declaredNone;
    invalidateDeclaration();
  }

  public boolean isProfessionalAchievementsDeclaredNone() {
    return professionalAchievementsDeclaredNone;
  }

  public void acceptDeclaration(UUID applicantUserId, String version, Instant acceptedAt) {
    if (status != ApplicationStatus.DRAFT) {
      throw new IllegalStateException(
          "Only a draft application can accept the applicant declaration.");
    }
    if (!getApplicant().getUserId().equals(applicantUserId)) {
      throw new IllegalArgumentException("Application not found.");
    }
    if (version == null || version.isBlank()) {
      throw new IllegalArgumentException("Declaration version is required.");
    }
    if (acceptedAt == null) {
      throw new IllegalArgumentException("Declaration acceptance time is required.");
    }
    declarationAcceptedAt = acceptedAt;
    declarationAcceptedByUserId = applicantUserId;
    declarationVersion = version.trim();
  }

  public void invalidateDeclaration() {
    if (status != ApplicationStatus.DRAFT) {
      return;
    }
    declarationAcceptedAt = null;
    declarationAcceptedByUserId = null;
    declarationVersion = null;
    sectionsComplete = false;
  }

  public boolean isSectionsComplete() {
    return sectionsComplete;
  }

  public boolean isDeclarationAccepted() {
    return declarationAcceptedAt != null && declarationAcceptedByUserId != null;
  }

  public LocalDate applicationDate() {
    Instant recordedAt = submittedAt == null ? getCreatedAt() : submittedAt;
    return recordedAt == null
        ? null
        : recordedAt.atZone(java.time.ZoneId.of("Africa/Harare")).toLocalDate();
  }

  public Integer ageAtApplication() {
    LocalDate date = applicationDate();
    LocalDate birth = applicant.getDateOfBirth();
    return birth == null || date == null || birth.isAfter(date)
        ? null
        : java.time.Period.between(birth, date).getYears();
  }

  public Instant getDeclarationAcceptedAt() {
    return declarationAcceptedAt;
  }

  public String getDeclarationVersion() {
    return declarationVersion;
  }

  public BigDecimal getCalculatedTotalPoints() {
    return calculatedTotalPoints;
  }

  public Instant getPointsCalculatedAt() {
    return pointsCalculatedAt;
  }

  public AdmissionCycle getAdmissionCycle() {
    return admissionCycle;
  }

  public UUID getIntakeAcademicYearId() {
    return intakeAcademicYearId;
  }

  /** Records the academic year of the Academic Setup intake this application belongs to. */
  public void recordIntakeAcademicYear(UUID academicYearId) {
    this.intakeAcademicYearId = academicYearId;
  }

  public UUID getIntakeId() {
    return intakeId;
  }

  public String getIntakeCode() {
    return intakeCode;
  }

  public String getIntakeName() {
    return intakeName;
  }

  public LocalDate getIntakeStartsOn() {
    return intakeStartsOn;
  }

  public LocalDate getIntakeEndsOn() {
    return intakeEndsOn;
  }

  public int getMaximumProgrammeChoices() {
    return maximumProgrammeChoices;
  }

  public Applicant getApplicant() {
    return applicant;
  }

  @Enumerated(EnumType.STRING)
  @Column(name = "entry_type", length = 16)
  private EntryType entryType;

  public EntryType getEntryType() {
    return entryType;
  }

  public void recordEntryType(EntryType selected) {
    if (applicationType.supportsEntryTypes())
      entryType = selected == null ? EntryType.NORMAL : selected;
    else if (selected != null)
      throw new IllegalArgumentException(
          "Entry type is only available for undergraduate applications.");
  }

  public ApplicationType getApplicationType() {
    return applicationType;
  }

  public String getApplicationNumber() {
    return applicationNumber;
  }

  public boolean isPaymentRequired() {
    return paymentRequired;
  }

  public ApplicationFeePolicySnapshot getApplicationFeePolicySnapshot() {
    return applicationFeePolicySnapshot;
  }

  public Instant getPaymentConfirmedAt() {
    return paymentConfirmedAt;
  }

  public UUID getPaymentOverrideByUserId() {
    return paymentOverrideByUserId;
  }

  public String getPaymentOverrideReason() {
    return paymentOverrideReason;
  }

  public ApplicationStatus getStatus() {
    return status;
  }

  public String getOfficialFirstName() {
    return officialFirstName;
  }

  public String getOfficialMiddleNames() {
    return officialMiddleNames;
  }

  public String getOfficialLastName() {
    return officialLastName;
  }

  public String getOfficialDisplayName() {
    return (officialFirstName
            + " "
            + (officialMiddleNames == null ? "" : officialMiddleNames + " ")
            + officialLastName)
        .trim();
  }

  public void synchronizeOfficialName(String firstName, String middleNames, String lastName) {
    officialFirstName = requiredName(firstName, "Official first name");
    officialMiddleNames = optionalName(middleNames);
    officialLastName = requiredName(lastName, "Official last name");
  }

  private void snapshotOfficialName(Applicant sourceApplicant) {
    officialFirstName = sourceApplicant.getFirstName();
    officialMiddleNames = sourceApplicant.getMiddleNames();
    officialLastName = sourceApplicant.getLastName();
  }

  private String requiredName(String value, String label) {
    if (value == null || value.isBlank())
      throw new IllegalArgumentException(label + " is required.");
    return value.trim();
  }

  private String optionalName(String value) {
    return value == null || value.isBlank() ? null : value.trim();
  }

  public String getStatusCode() {
    return status.name();
  }

  public String getStatusReason() {
    return statusReason;
  }
}
