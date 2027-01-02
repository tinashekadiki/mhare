package zw.ac.uz.emhare.studentrecords.conversion.domain.model;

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
import zw.ac.uz.emhare.common.messaging.AcceptedOfferReadyForConversionEvent;
import zw.ac.uz.emhare.common.persistence.AuditableEntity;
import zw.ac.uz.emhare.studentrecords.conversion.*;

/**
 * @author Tinashe K
 */
@Audited
@Entity
@SQLRestriction("deleted_at IS NULL")
@Table(name = "student_programme_enrolments")
public class StudentProgrammeEnrolment extends AuditableEntity {

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "student_id", nullable = false)
  private StudentProfile student;

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "predecessor_enrolment_id")
  private StudentProgrammeEnrolment predecessorEnrolment;

  @Column(name = "source_offer_id", nullable = false)
  private UUID sourceOfferId;

  @Column(name = "source_programme_choice_id", nullable = false)
  private UUID sourceProgrammeChoiceId;

  @Column(name = "programme_id", nullable = false)
  private UUID programmeId;

  @Column(name = "programme_version_id")
  private UUID programmeVersionId;

  @Column(name = "programme_code", nullable = false, length = 50)
  private String programmeCode;

  @Column(name = "programme_name", nullable = false, length = 200)
  private String programmeName;

  @Column(name = "intake_id", nullable = false)
  private UUID intakeId;

  @Column(name = "commencement_date", nullable = false)
  private LocalDate commencementDate;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 30)
  private ProgrammeEnrolmentStatus status;

  @Column(name = "status_reason", nullable = false, length = 1000)
  private String statusReason;

  @Column(name = "approved_by_user_id")
  private UUID approvedByUserId;

  @Column(name = "approved_at")
  private Instant approvedAt;

  @Column(name = "ended_at")
  private Instant endedAt;

  protected StudentProgrammeEnrolment() {}

  public StudentProgrammeEnrolment(
      StudentProfile student, AcceptedOfferReadyForConversionEvent event) {
    this.student = student;
    this.sourceOfferId = event.offerId();
    this.sourceProgrammeChoiceId = event.programmeChoiceId();
    this.programmeId = event.programmeId();
    this.programmeVersionId = event.programmeVersionId();
    this.programmeCode = event.programmeCode();
    this.programmeName = event.programmeName();
    this.intakeId = event.intakeId();
    this.commencementDate = event.commencementDate();
    this.status = ProgrammeEnrolmentStatus.PROVISIONING;
    this.statusReason = "Created from accepted offer " + event.offerNumber() + ".";
  }

  public void activate(Instant now) {
    if (status != ProgrammeEnrolmentStatus.PROVISIONING) {
      throw new IllegalStateException("Only a provisioning programme enrolment can be activated.");
    }
    status = ProgrammeEnrolmentStatus.ACTIVE;
    statusReason = "Finance account and student portal access provisioned.";
    approvedAt = now;
  }

  public StudentProgrammeEnrolment(
      StudentProgrammeEnrolment source,
      UUID targetProgrammeId,
      UUID targetProgrammeVersionId,
      String targetProgrammeCode,
      String targetProgrammeName,
      LocalDate effectiveDate,
      UUID approvedByUserId,
      Instant approvedAt) {
    if (source == null || !source.isActive()) {
      throw new IllegalStateException("A transfer requires an active source programme enrolment.");
    }
    // Hibernate can lazily enhance these attributes on a managed source entity. Read them
    // through accessors so the successor never bypasses the persistence interceptor.
    this.student = source.getStudent();
    this.predecessorEnrolment = source;
    this.sourceOfferId = source.getSourceOfferId();
    this.sourceProgrammeChoiceId = source.getSourceProgrammeChoiceId();
    this.programmeId = java.util.Objects.requireNonNull(targetProgrammeId);
    this.programmeVersionId = java.util.Objects.requireNonNull(targetProgrammeVersionId);
    this.programmeCode = requireText(targetProgrammeCode, "Target programme code");
    this.programmeName = requireText(targetProgrammeName, "Target programme name");
    this.intakeId = source.getIntakeId();
    this.commencementDate = java.util.Objects.requireNonNull(effectiveDate);
    this.status = ProgrammeEnrolmentStatus.ACTIVE;
    this.statusReason = "Created by an approved programme transfer.";
    this.approvedByUserId = java.util.Objects.requireNonNull(approvedByUserId);
    this.approvedAt = java.util.Objects.requireNonNull(approvedAt);
  }

  public LocalDate completionDate() {
    return endedAt.atZone(java.time.ZoneId.of("Africa/Harare")).toLocalDate();
  }

  public void closeFor(StudentStatus outcome, String reason, Instant at) {
    if (status == ProgrammeEnrolmentStatus.PROVISIONING)
      throw new IllegalStateException("Finish student conversion before closing the programme.");
    status =
        outcome == StudentStatus.GRADUATED
            ? ProgrammeEnrolmentStatus.COMPLETED
            : ProgrammeEnrolmentStatus.WITHDRAWN;
    statusReason = requireText(reason, "Programme closure reason");
    endedAt = at;
  }

  public void markTransferred(String reason, Instant transferredAt) {
    if (!isActive()) {
      throw new IllegalStateException("Only an active programme enrolment can be transferred.");
    }
    status = ProgrammeEnrolmentStatus.TRANSFERRED;
    statusReason = requireText(reason, "Transfer reason");
    endedAt = java.util.Objects.requireNonNull(transferredAt);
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

  public StudentProgrammeEnrolment getPredecessorEnrolment() {
    return predecessorEnrolment;
  }

  public UUID getProgrammeId() {
    return programmeId;
  }

  public void assignRegistrationCurriculum(UUID approvedVersionId) {
    if (programmeVersionId != null) {
      throw new IllegalStateException("This enrolment already has an assigned curriculum.");
    }
    programmeVersionId = java.util.Objects.requireNonNull(approvedVersionId);
  }

  public UUID getProgrammeVersionId() {
    return programmeVersionId;
  }

  public String getProgrammeCode() {
    return programmeCode;
  }

  public String getProgrammeName() {
    return programmeName;
  }

  public UUID getIntakeId() {
    return intakeId;
  }

  public LocalDate getCommencementDate() {
    return commencementDate;
  }

  public ProgrammeEnrolmentStatus getStatus() {
    return status;
  }

  public String getStatusReason() {
    return statusReason;
  }

  public Instant getApprovedAt() {
    return approvedAt;
  }

  public UUID getSourceOfferId() {
    return sourceOfferId;
  }

  public UUID getSourceProgrammeChoiceId() {
    return sourceProgrammeChoiceId;
  }

  public boolean isActive() {
    return status == ProgrammeEnrolmentStatus.ACTIVE;
  }
}
