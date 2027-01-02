package zw.ac.uz.emhare.studentrecords.conversion;

import java.util.*;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import zw.ac.uz.emhare.common.persistence.RegisterQuery;
import zw.ac.uz.emhare.common.persistence.RegisterReader;
import zw.ac.uz.emhare.studentrecords.conversion.api.model.StudentContactUpdateRequest;
import zw.ac.uz.emhare.studentrecords.conversion.api.model.StudentPhotoLinkRequest;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentProfile;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentProgrammeEnrolment;
import zw.ac.uz.emhare.studentrecords.conversion.infrastructure.persistence.StudentProfileRepository;
import zw.ac.uz.emhare.studentrecords.conversion.infrastructure.persistence.StudentProgrammeEnrolmentRepository;
import zw.ac.uz.emhare.studentrecords.integration.DocumentsReportingClient;

/**
 * @author Tinashe K
 */
@Service
public class StudentSelfServiceService {

  private final StudentProfileRepository studentRepository;
  private final RegisterReader reader;
  private final StudentProgrammeEnrolmentRepository enrolments;
  private final DocumentsReportingClient documentsReportingClient;

  public StudentSelfServiceService(
      StudentProfileRepository studentRepository,
      RegisterReader reader,
      StudentProgrammeEnrolmentRepository enrolments,
      DocumentsReportingClient documentsReportingClient) {
    this.studentRepository = studentRepository;
    this.reader = reader;
    this.enrolments = enrolments;
    this.documentsReportingClient = documentsReportingClient;
  }

  @Transactional(readOnly = true)
  public FurtherStudy furtherStudy(UUID userId) {
    var student = requireStudent(userId);
    return FurtherStudy.from(
        student,
        enrolments.findAllByStudentIdAndDeletedAtIsNullOrderByCommencementDateDesc(
            student.getId()));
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
    return workspace(student);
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
    return workspace(student);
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
    return workspace(student);
  }

  private StudentWorkspaceSummary workspace(StudentProfile student) {
    var history = readEnrolments(student.getId(), false, Map.of());
    var current = readEnrolments(student.getId(), true, Map.of("size", "1"));
    return StudentWorkspaceSummary.from(
        student,
        history.getContent(),
        history.getTotalElements(),
        current.getTotalElements(),
        current.stream().findFirst().orElse(null));
  }

  public record EnrolmentPage(
      List<StudentWorkspaceSummary.ProgrammeEnrolmentSummary> items, long totalElements) {}

  @Transactional(readOnly = true)
  public EnrolmentPage enrolments(UUID userId, boolean active, Map<String, String> params) {
    var page = readEnrolments(requireStudent(userId).getId(), active, params);
    return new EnrolmentPage(
        page.map(StudentWorkspaceSummary.ProgrammeEnrolmentSummary::from).getContent(),
        page.getTotalElements());
  }

  private Page<StudentProgrammeEnrolment> readEnrolments(
      UUID studentId, boolean active, Map<String, String> params) {
    String scope =
        "from StudentProgrammeEnrolment r where r.student.id=:student and r.deletedAt is null";
    var bindings = new HashMap<String, Object>();
    bindings.put("student", studentId);
    if (active) scope += " and r.status=ACTIVE";
    if (params.containsKey("ids")) {
      var ids = List.of(params.get("ids").split(","));
      if (ids.size() > 100) throw new IllegalArgumentException("Select up to 100 enrolments.");
      scope += " and r.id in :ids";
      bindings.put("ids", ids.stream().map(UUID::fromString).toList());
    }
    return reader.read(
        StudentProgrammeEnrolment.class,
        scope,
        bindings,
        Map.of(
            "programmeCode",
            List.of("r.programmeCode"),
            "programmeName",
            List.of("r.programmeName"),
            "status",
            List.of("r.status"),
            "commencementDate",
            List.of("r.commencementDate")),
        "r.commencementDate desc",
        params,
        RegisterQuery.page(
            Integer.parseInt(params.getOrDefault("page", "0")),
            Integer.parseInt(params.getOrDefault("size", "25"))));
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
