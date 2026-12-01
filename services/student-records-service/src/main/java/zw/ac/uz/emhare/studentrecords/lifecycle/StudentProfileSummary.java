package zw.ac.uz.emhare.studentrecords.lifecycle;

import java.time.LocalDate;
import java.util.UUID;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentProfile;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentStatus;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentType;

/**
 * @author Tinashe K
 */
public record StudentProfileSummary(
    UUID id,
    String studentNumber,
    String firstName,
    String middleNames,
    String lastName,
    String primaryEmail,
    String primaryPhone,
    LocalDate dateOfBirth,
    String genderCode,
    String disabilityStatusCode,
    StudentType studentType,
    StudentStatus status,
    LocalDate statusEffectiveFrom,
    LocalDate statusEffectiveUntil,
    UUID photoDocumentId,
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
    String medicalInformation,
    Integer expectedGraduationYear,
    String currentSpecialisation,
    long version) {

  public static StudentProfileSummary from(StudentProfile student) {
    return new StudentProfileSummary(
        student.getId(),
        student.getStudentNumber(),
        student.getFirstName(),
        student.getMiddleNames(),
        student.getLastName(),
        student.getPrimaryEmail(),
        student.getPrimaryPhone(),
        student.getDateOfBirth(),
        student.getGenderCode(),
        student.getDisabilityStatusCode(),
        student.getStudentType(),
        student.getStatus(),
        student.getStatusEffectiveFrom(),
        student.getStatusEffectiveUntil(),
        student.getPhotoDocumentId(),
        student.getPostalAddress(),
        student.getResidentialAddress(),
        student.getEmergencyContactName(),
        student.getEmergencyContactRelationship(),
        student.getEmergencyContactPhone(),
        student.getEmergencyContactEmail(),
        student.getNextOfKinName(),
        student.getNextOfKinRelationship(),
        student.getNextOfKinPhone(),
        student.getNextOfKinEmail(),
        student.getNextOfKinAddress(),
        student.getMedicalInformation(),
        student.getExpectedGraduationYear(),
        student.getCurrentSpecialisation(),
        student.getVersion());
  }
}
