package zw.ac.uz.emhare.studentrecords.identitycard.domain.model;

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

/** One immutable-version official student identity-card request and lifecycle. @author Tinashe K */
@Audited
@Entity
@SQLRestriction("deleted_at IS NULL")
@Table(name = "student_identity_cards")
public class StudentIdentityCard extends AuditableEntity {
  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "student_id", nullable = false)
  private StudentProfile student;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "programme_enrolment_id", nullable = false)
  private StudentProgrammeEnrolment programmeEnrolment;

  @Column(name = "card_number", nullable = false, length = 100)
  private String cardNumber;

  @Column(name = "card_version", nullable = false)
  private int cardVersion;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 30)
  private StudentIdentityCardStatus status;

  @Column(name = "student_number", nullable = false, length = 40)
  private String studentNumber;

  @Column(name = "cardholder_name", nullable = false, length = 400)
  private String cardholderName;

  @Column(name = "programme_id", nullable = false)
  private UUID programmeId;

  @Column(name = "programme_version_id", nullable = false)
  private UUID programmeVersionId;

  @Column(name = "programme_code", nullable = false, length = 50)
  private String programmeCode;

  @Column(name = "programme_name", nullable = false, length = 200)
  private String programmeName;

  @Column(name = "academic_unit_code", length = 50)
  private String academicUnitCode;

  @Column(name = "academic_unit_name", length = 200)
  private String academicUnitName;

  @Column(name = "photo_document_id")
  private UUID photoDocumentId;

  @Column(name = "barcode_payload", nullable = false, length = 500)
  private String barcodePayload;

  @Column(name = "issue_date", nullable = false)
  private LocalDate issueDate;

  @Column(name = "expiry_date", nullable = false)
  private LocalDate expiryDate;

  @Column(name = "generated_document_id")
  private UUID generatedDocumentId;

  @Column(name = "requested_by_user_id", nullable = false)
  private UUID requestedByUserId;

  @Column(name = "requested_at", nullable = false)
  private Instant requestedAt;

  @Column(name = "issued_at")
  private Instant issuedAt;

  @Column(name = "status_reason", nullable = false, length = 1000)
  private String statusReason;

  protected StudentIdentityCard() {}

  public StudentIdentityCard(
      StudentProfile student,
      StudentProgrammeEnrolment programmeEnrolment,
      String academicUnitCode,
      String academicUnitName,
      int cardVersion,
      String reason,
      UUID requestedByUserId,
      Instant requestedAt,
      LocalDate issueDate,
      LocalDate expiryDate) {
    if (student == null || programmeEnrolment == null || requestedByUserId == null) {
      throw new IllegalArgumentException(
          "Student, programme enrolment, and requester are required.");
    }
    if (!student.isActive() || !programmeEnrolment.isActive()) {
      throw new IllegalStateException("An active student and programme enrolment are required.");
    }
    if (cardVersion < 1
        || issueDate == null
        || expiryDate == null
        || expiryDate.isBefore(issueDate)) {
      throw new IllegalArgumentException("A valid card version and issue period are required.");
    }
    this.student = student;
    this.programmeEnrolment = programmeEnrolment;
    this.cardVersion = cardVersion;
    this.cardNumber = "SID-" + student.getStudentNumber() + "-V" + cardVersion;
    this.status = StudentIdentityCardStatus.REQUESTED;
    this.studentNumber = student.getStudentNumber();
    this.cardholderName = fullName(student);
    this.programmeId = programmeEnrolment.getProgrammeId();
    this.programmeVersionId = programmeEnrolment.getProgrammeVersionId();
    this.programmeCode = programmeEnrolment.getProgrammeCode();
    this.programmeName = programmeEnrolment.getProgrammeName();
    this.academicUnitCode = requireText(academicUnitCode, "Academic unit code");
    this.academicUnitName = requireText(academicUnitName, "Academic unit name");
    this.photoDocumentId = student.getPhotoDocumentId();
    this.barcodePayload = "EMHARE:STUDENT:" + student.getStudentNumber() + ":V" + cardVersion;
    this.issueDate = issueDate;
    this.expiryDate = expiryDate;
    this.requestedByUserId = requestedByUserId;
    this.requestedAt = requestedAt;
    this.statusReason = requireReason(reason);
  }

  public void markIssued(UUID documentId, Instant storedAt) {
    if (status != StudentIdentityCardStatus.REQUESTED
        && status != StudentIdentityCardStatus.GENERATING) {
      throw new IllegalStateException("Only a requested identity card can be issued.");
    }
    if (documentId == null || storedAt == null) {
      throw new IllegalArgumentException("Generated document and storage time are required.");
    }
    generatedDocumentId = documentId;
    issuedAt = storedAt;
    status = StudentIdentityCardStatus.ISSUED;
    statusReason = "Official student identity card generated and stored.";
  }

  public void markGenerating() {
    if (status != StudentIdentityCardStatus.REQUESTED) {
      throw new IllegalStateException("Only a requested identity card can begin generation.");
    }
    status = StudentIdentityCardStatus.GENERATING;
    statusReason = "Official student identity-card generation requested.";
  }

  public void markReplaced(String reason) {
    String validatedReason = requireReason(reason);
    if (status != StudentIdentityCardStatus.LOST
        && status != StudentIdentityCardStatus.STOLEN
        && status != StudentIdentityCardStatus.EXPIRED) {
      throw new IllegalStateException("Only an unavailable identity card can be replaced.");
    }
    status = StudentIdentityCardStatus.REPLACED;
    statusReason = validatedReason;
  }

  public void expire(Instant expiredAt) {
    if (status != StudentIdentityCardStatus.ISSUED || expiredAt == null) {
      throw new IllegalStateException("Only an issued identity card can expire.");
    }
    status = StudentIdentityCardStatus.EXPIRED;
    statusReason = "Identity card expired on " + expiryDate + ".";
  }

  public void cancel(String reason, UUID actorUserId) {
    String validatedReason = requireReason(reason);
    if (status != StudentIdentityCardStatus.REQUESTED
        && status != StudentIdentityCardStatus.GENERATING
        && status != StudentIdentityCardStatus.ISSUED) {
      throw new IllegalStateException("Only a current identity card can be cancelled.");
    }
    if (actorUserId == null) {
      throw new IllegalArgumentException("The cancelling user is required.");
    }
    status = StudentIdentityCardStatus.CANCELLED;
    statusReason = validatedReason;
  }

  public void requireIssuedForReprint(String reason, UUID actorUserId) {
    if (status != StudentIdentityCardStatus.ISSUED || generatedDocumentId == null) {
      throw new IllegalStateException("Only an issued identity card can be reprinted.");
    }
    if (actorUserId == null) {
      throw new IllegalArgumentException("The reprint authorising user is required.");
    }
    requireReason(reason);
  }

  public void reportUnavailable(
      StudentIdentityCardStatus unavailableStatus, String reason, UUID actorUserId) {
    String validatedReason = requireReason(reason);
    if (status != StudentIdentityCardStatus.ISSUED) {
      throw new IllegalStateException("Only an issued identity card can be reported unavailable.");
    }
    if (unavailableStatus != StudentIdentityCardStatus.LOST
        && unavailableStatus != StudentIdentityCardStatus.STOLEN) {
      throw new IllegalArgumentException("Identity card may only be reported lost or stolen.");
    }
    if (actorUserId == null) {
      throw new IllegalArgumentException("The reporting user is required.");
    }
    status = unavailableStatus;
    statusReason = validatedReason;
  }

  private static String fullName(StudentProfile student) {
    return String.join(
            " ",
            student.getFirstName(),
            student.getMiddleNames() == null ? "" : student.getMiddleNames(),
            student.getLastName())
        .replaceAll("\\s+", " ")
        .trim();
  }

  private static String requireReason(String value) {
    if (value == null || value.isBlank()) {
      throw new IllegalArgumentException("Identity-card request reason is required.");
    }
    return value.trim();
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

  public StudentProgrammeEnrolment getProgrammeEnrolment() {
    return programmeEnrolment;
  }

  public String getCardNumber() {
    return cardNumber;
  }

  public int getCardVersion() {
    return cardVersion;
  }

  public StudentIdentityCardStatus getStatus() {
    return status;
  }

  public String getStudentNumber() {
    return studentNumber;
  }

  public String getCardholderName() {
    return cardholderName;
  }

  public UUID getProgrammeId() {
    return programmeId;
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

  public String getAcademicUnitCode() {
    return academicUnitCode;
  }

  public String getAcademicUnitName() {
    return academicUnitName;
  }

  public UUID getPhotoDocumentId() {
    return photoDocumentId;
  }

  public String getBarcodePayload() {
    return barcodePayload;
  }

  public LocalDate getIssueDate() {
    return issueDate;
  }

  public LocalDate getExpiryDate() {
    return expiryDate;
  }

  public UUID getGeneratedDocumentId() {
    return generatedDocumentId;
  }

  public UUID getRequestedByUserId() {
    return requestedByUserId;
  }

  public Instant getRequestedAt() {
    return requestedAt;
  }

  public Instant getIssuedAt() {
    return issuedAt;
  }

  public String getStatusReason() {
    return statusReason;
  }
}
