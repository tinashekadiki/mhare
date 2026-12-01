package zw.ac.uz.emhare.studentrecords.conversion;

import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import zw.ac.uz.emhare.studentrecords.conversion.api.model.StudentContactUpdateRequest;
import zw.ac.uz.emhare.studentrecords.conversion.api.model.StudentPhotoLinkRequest;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentProfile;
import zw.ac.uz.emhare.studentrecords.conversion.infrastructure.persistence.StudentProfileRepository;
import zw.ac.uz.emhare.studentrecords.conversion.infrastructure.persistence.StudentProgrammeEnrolmentRepository;
import zw.ac.uz.emhare.studentrecords.integration.DocumentsReportingClient;

/**
 * @author Tinashe K
 */
@Service
public class StudentSelfServiceService {

  private final StudentProfileRepository studentRepository;
  private final StudentProgrammeEnrolmentRepository programmeEnrolmentRepository;
  private final DocumentsReportingClient documentsReportingClient;

  public StudentSelfServiceService(
      StudentProfileRepository studentRepository,
      StudentProgrammeEnrolmentRepository programmeEnrolmentRepository,
      DocumentsReportingClient documentsReportingClient) {
    this.studentRepository = studentRepository;
    this.programmeEnrolmentRepository = programmeEnrolmentRepository;
    this.documentsReportingClient = documentsReportingClient;
  }

  @Transactional(readOnly = true)
  public StudentWorkspaceSummary workspaceForUser(UUID userId) {
    StudentProfile student =
        studentRepository
            .findByUserIdAndDeletedAtIsNull(userId)
            .orElseThrow(
                () ->
                    new IllegalArgumentException(
                        "No student record is linked to the authenticated user."));
    return StudentWorkspaceSummary.from(
        student,
        programmeEnrolmentRepository
            .findAllByStudentIdAndDeletedAtIsNullOrderByCommencementDateDesc(student.getId()));
  }

  @Transactional
  public StudentWorkspaceSummary updateContactAndWellbeing(
      UUID userId, StudentContactUpdateRequest request) {
    StudentProfile student =
        studentRepository
            .findByUserIdAndDeletedAtIsNull(userId)
            .orElseThrow(
                () ->
                    new IllegalArgumentException(
                        "No student record is linked to the authenticated user."));
    if (student.getVersion() != request.expectedVersion()) {
      throw new IllegalStateException("The student profile changed. Refresh and try again.");
    }
    student.updateContactAndWellbeing(
        request.primaryPhone(),
        request.postalAddress(),
        request.residentialAddress(),
        request.emergencyContactName(),
        request.emergencyContactRelationship(),
        request.emergencyContactPhone(),
        request.emergencyContactEmail(),
        request.nextOfKinName(),
        request.nextOfKinRelationship(),
        request.nextOfKinPhone(),
        request.nextOfKinEmail(),
        request.nextOfKinAddress(),
        request.medicalInformation());
    studentRepository.save(student);
    return StudentWorkspaceSummary.from(
        student,
        programmeEnrolmentRepository
            .findAllByStudentIdAndDeletedAtIsNullOrderByCommencementDateDesc(student.getId()));
  }

  @Transactional
  public StudentWorkspaceSummary linkVerifiedPhoto(UUID userId, StudentPhotoLinkRequest request) {
    StudentProfile student = requireStudent(userId);
    if (student.getVersion() != request.expectedVersion()) {
      throw new IllegalStateException("The student profile changed. Refresh and try again.");
    }
    UUID verifiedPhotoDocumentId =
        documentsReportingClient.requireVerifiedStudentPhoto(
            request.photoDocumentId(), student.getId(), userId);
    student.linkVerifiedPhoto(verifiedPhotoDocumentId);
    studentRepository.save(student);
    return StudentWorkspaceSummary.from(
        student,
        programmeEnrolmentRepository
            .findAllByStudentIdAndDeletedAtIsNullOrderByCommencementDateDesc(student.getId()));
  }

  private StudentProfile requireStudent(UUID userId) {
    return studentRepository
        .findByUserIdAndDeletedAtIsNull(userId)
        .orElseThrow(
            () ->
                new IllegalArgumentException(
                    "No student record is linked to the authenticated user."));
  }
}
