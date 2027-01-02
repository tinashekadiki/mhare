package zw.ac.uz.emhare.studentrecords.conversion.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.envers.Audited;
import org.hibernate.type.SqlTypes;
import zw.ac.uz.emhare.common.contact.PhoneNumbers;
import zw.ac.uz.emhare.common.messaging.AcceptedOfferReadyForConversionEvent;
import zw.ac.uz.emhare.common.persistence.AuditableEntity;
import zw.ac.uz.emhare.studentrecords.conversion.*;

/**
 * @author Tinashe K
 */
@Audited
@Entity
@SQLRestriction("deleted_at IS NULL")
@Table(name = "students")
public class StudentProfile extends AuditableEntity {

  @Column(name = "student_number", nullable = false, length = 40)
  private String studentNumber;

  @Column(name = "user_id", nullable = false)
  private UUID userId;

  @Column(name = "source_applicant_id", nullable = false)
  private UUID sourceApplicantId;

  @Column(name = "source_applicant_number", nullable = false, length = 40)
  private String sourceApplicantNumber;

  @Column(name = "source_application_id", nullable = false)
  private UUID sourceApplicationId;

  @Column(name = "source_offer_id", nullable = false)
  private UUID sourceOfferId;

  @Column(name = "applicant_category_code", nullable = false, length = 30)
  private String applicantCategoryCode;

  @Column(name = "first_name", nullable = false, length = 100)
  private String firstName;

  @Column(name = "middle_names", length = 150)
  private String middleNames;

  @Column(name = "last_name", nullable = false, length = 100)
  private String lastName;

  @Column(name = "date_of_birth")
  private java.time.LocalDate dateOfBirth;

  @Column(name = "gender_code", length = 30)
  private String genderCode;

  @Column(name = "national_id_number", length = 50)
  private String nationalIdNumber;

  @Column(name = "passport_number", length = 50)
  private String passportNumber;

  @Column(name = "primary_email", nullable = false, length = 200)
  private String primaryEmail;

  @Column(name = "primary_phone", length = 50)
  private String primaryPhone;

  @Column(name = "postal_address", length = 500)
  private String postalAddress;

  @Column(name = "residential_address", length = 500)
  private String residentialAddress;

  @Column(name = "disability_status_code", length = 30)
  private String disabilityStatusCode;

  @Column(name = "special_needs", length = 1000)
  private String specialNeeds;

  @Column(name = "sponsor_type_code", length = 30)
  private String sponsorTypeCode;

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "sponsor_details", columnDefinition = "jsonb")
  private String sponsorDetails;

  @Enumerated(EnumType.STRING)
  @Column(name = "student_type_code", nullable = false, length = 30)
  private StudentType studentType;

  @Column(name = "photo_document_id")
  private UUID photoDocumentId;

  @Column(name = "emergency_contact_name", length = 250)
  private String emergencyContactName;

  @Column(name = "emergency_contact_relationship", length = 100)
  private String emergencyContactRelationship;

  @Column(name = "emergency_contact_phone", length = 50)
  private String emergencyContactPhone;

  @Column(name = "emergency_contact_email", length = 200)
  private String emergencyContactEmail;

  @Column(name = "next_of_kin_name", length = 250)
  private String nextOfKinName;

  @Column(name = "next_of_kin_relationship", length = 100)
  private String nextOfKinRelationship;

  @Column(name = "next_of_kin_phone", length = 50)
  private String nextOfKinPhone;

  @Column(name = "next_of_kin_email", length = 200)
  private String nextOfKinEmail;

  @Column(name = "next_of_kin_address", length = 500)
  private String nextOfKinAddress;

  @Column(name = "medical_information", length = 2000)
  private String medicalInformation;

  @Column(name = "status_effective_from")
  private LocalDate statusEffectiveFrom;

  @Column(name = "status_effective_until")
  private LocalDate statusEffectiveUntil;

  @Column(name = "expected_graduation_year")
  private Integer expectedGraduationYear;

  @Column(name = "current_specialisation", length = 200)
  private String currentSpecialisation;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 30)
  private StudentStatus status;

  @Column(name = "activated_at")
  private Instant activatedAt;

  protected StudentProfile() {}

  public StudentProfile(String studentNumber, AcceptedOfferReadyForConversionEvent event) {
    this.studentNumber = requireText(studentNumber, "Student number");
    this.userId = event.applicantUserId();
    this.sourceApplicantId = event.applicantId();
    this.sourceApplicantNumber = requireText(event.applicantNumber(), "Applicant number");
    this.sourceApplicationId = event.applicationId();
    this.sourceOfferId = event.offerId();
    this.applicantCategoryCode = requireText(event.applicantCategoryCode(), "Applicant category");
    this.firstName = requireText(event.firstName(), "First name");
    this.lastName = requireText(event.lastName(), "Last name");
    this.primaryEmail = requireText(event.primaryEmail(), "Primary email");
    inheritApplicantPhone(event.primaryPhone());
    this.studentType = StudentType.REGULAR;
    this.status = StudentStatus.PROVISIONING;
  }

  public void inheritApplicantPhone(String applicantPhone) {
    if (primaryPhone == null) primaryPhone = nullableText(applicantPhone);
  }

  public void activate(Instant now) {
    if (status != StudentStatus.PROVISIONING) {
      throw new IllegalStateException("Only a provisioning student can be activated.");
    }
    status = StudentStatus.ACTIVE;
    activatedAt = now;
  }

  private static String requireText(String value, String label) {
    if (value == null || value.isBlank())
      throw new IllegalArgumentException(label + " is required.");
    return value.trim();
  }

  public String getStudentNumber() {
    return studentNumber;
  }

  public UUID getUserId() {
    return userId;
  }

  public UUID getSourceApplicationId() {
    return sourceApplicationId;
  }

  public UUID getSourceOfferId() {
    return sourceOfferId;
  }

  public String getFirstName() {
    return firstName;
  }

  public String getMiddleNames() {
    return middleNames;
  }

  public String getLastName() {
    return lastName;
  }

  public String getPrimaryEmail() {
    return primaryEmail;
  }

  public String getPrimaryPhone() {
    return primaryPhone;
  }

  public java.time.LocalDate getDateOfBirth() {
    return dateOfBirth;
  }

  public String getGenderCode() {
    return genderCode;
  }

  public String getDisabilityStatusCode() {
    return disabilityStatusCode;
  }

  public StudentStatus getStatus() {
    return status;
  }

  public Instant getActivatedAt() {
    return activatedAt;
  }

  public boolean isActive() {
    return status == StudentStatus.ACTIVE;
  }

  public void updateContactAndWellbeing(
      String primaryPhone,
      String postalAddress,
      String residentialAddress,
      String emergencyContactName,
      String emergencyContactRelationship,
      String emergencyContactPhone,
      String emergencyContactEmail,
      String nextOfKinName,
      String nextOfKinRelationship,
      String nextOfKinPhone,
      String nextOfKinEmail,
      String nextOfKinAddress,
      String medicalInformation) {
    this.primaryPhone = PhoneNumbers.optional(primaryPhone);
    this.postalAddress = nullableText(postalAddress);
    this.residentialAddress = nullableText(residentialAddress);
    this.emergencyContactName = nullableText(emergencyContactName);
    this.emergencyContactRelationship = nullableText(emergencyContactRelationship);
    this.emergencyContactPhone = PhoneNumbers.optional(emergencyContactPhone);
    this.emergencyContactEmail = nullableText(emergencyContactEmail);
    this.nextOfKinName = nullableText(nextOfKinName);
    this.nextOfKinRelationship = nullableText(nextOfKinRelationship);
    this.nextOfKinPhone = PhoneNumbers.optional(nextOfKinPhone);
    this.nextOfKinEmail = nullableText(nextOfKinEmail);
    this.nextOfKinAddress = nullableText(nextOfKinAddress);
    this.medicalInformation = nullableText(medicalInformation);
  }

  public void applyStatusChange(
      StudentStatus requestedStatus, LocalDate effectiveFrom, LocalDate effectiveUntil) {
    if (requestedStatus == null || requestedStatus == StudentStatus.PROVISIONING) {
      throw new IllegalArgumentException("A governed student status is required.");
    }
    if (effectiveFrom != null && effectiveUntil != null && effectiveUntil.isBefore(effectiveFrom)) {
      throw new IllegalArgumentException("Status end date cannot precede its start date.");
    }
    status = requestedStatus;
    statusEffectiveFrom = effectiveFrom;
    statusEffectiveUntil = effectiveUntil;
  }

  public void applyStudentTypeChange(StudentType requestedStudentType) {
    if (requestedStudentType == null) {
      throw new IllegalArgumentException("Student type is required.");
    }
    studentType = requestedStudentType;
  }

  public void linkVerifiedPhoto(UUID verifiedPhotoDocumentId) {
    if (verifiedPhotoDocumentId == null) {
      throw new IllegalArgumentException("A verified student photo document is required.");
    }
    photoDocumentId = verifiedPhotoDocumentId;
  }

  private static String nullableText(String value) {
    return value == null || value.isBlank() ? null : value.trim();
  }

  public StudentType getStudentType() {
    return studentType;
  }

  public UUID getPhotoDocumentId() {
    return photoDocumentId;
  }

  public String getPostalAddress() {
    return postalAddress;
  }

  public String getResidentialAddress() {
    return residentialAddress;
  }

  public String getEmergencyContactName() {
    return emergencyContactName;
  }

  public String getEmergencyContactRelationship() {
    return emergencyContactRelationship;
  }

  public String getEmergencyContactPhone() {
    return emergencyContactPhone;
  }

  public String getEmergencyContactEmail() {
    return emergencyContactEmail;
  }

  public String getNextOfKinName() {
    return nextOfKinName;
  }

  public String getNextOfKinRelationship() {
    return nextOfKinRelationship;
  }

  public String getNextOfKinPhone() {
    return nextOfKinPhone;
  }

  public String getNextOfKinEmail() {
    return nextOfKinEmail;
  }

  public String getNextOfKinAddress() {
    return nextOfKinAddress;
  }

  public String getMedicalInformation() {
    return medicalInformation;
  }

  public LocalDate getStatusEffectiveFrom() {
    return statusEffectiveFrom;
  }

  public LocalDate getStatusEffectiveUntil() {
    return statusEffectiveUntil;
  }

  public Integer getExpectedGraduationYear() {
    return expectedGraduationYear;
  }

  public String getCurrentSpecialisation() {
    return currentSpecialisation;
  }
}
