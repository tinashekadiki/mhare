package zw.ac.uz.emhare.studentrecords.conversion;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.ProgrammeEnrolmentStatus;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentProfile;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentProgrammeEnrolment;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentStatus;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentType;

/**
 * @author Tinashe K
 */
public record StudentWorkspaceSummary(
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
    Instant activatedAt,
    long version,
    List<ProgrammeEnrolmentSummary> programmeEnrolments,
    long programmeEnrolmentCount,
    long activeProgrammeEnrolmentCount,
    ProgrammeEnrolmentSummary defaultProgrammeEnrolment) {

  public record ProgrammeEnrolmentSummary(
      UUID id,
      UUID programmeId,
      UUID programmeVersionId,
      String programmeCode,
      String programmeName,
      UUID intakeId,
      LocalDate commencementDate,
      ProgrammeEnrolmentStatus status,
      String statusReason,
      Instant approvedAt) {

    static ProgrammeEnrolmentSummary from(StudentProgrammeEnrolment enrolment) {
      return new ProgrammeEnrolmentSummary(
          enrolment.getId(),
          enrolment.getProgrammeId(),
          enrolment.getProgrammeVersionId(),
          enrolment.getProgrammeCode(),
          enrolment.getProgrammeName(),
          enrolment.getIntakeId(),
          enrolment.getCommencementDate(),
          enrolment.getStatus(),
          enrolment.getStatusReason(),
          enrolment.getApprovedAt());
    }
  }

  static StudentWorkspaceSummary from(
      StudentProfile student,
      List<StudentProgrammeEnrolment> programmeEnrolments,
      long total,
      long active,
      StudentProgrammeEnrolment defaultEnrolment) {
    return new StudentWorkspaceSummary(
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
        student.getActivatedAt(),
        student.getVersion(),
        programmeEnrolments.stream().map(ProgrammeEnrolmentSummary::from).toList(),
        total,
        active,
        defaultEnrolment == null ? null : ProgrammeEnrolmentSummary.from(defaultEnrolment));
  }
}
