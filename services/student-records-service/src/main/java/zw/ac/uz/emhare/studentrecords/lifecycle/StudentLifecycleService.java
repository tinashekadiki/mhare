package zw.ac.uz.emhare.studentrecords.lifecycle;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import zw.ac.uz.emhare.common.persistence.RegisterReader;
import zw.ac.uz.emhare.studentrecords.conversion.FurtherStudy;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentProfile;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentStatus;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentStatusEvent;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentType;
import zw.ac.uz.emhare.studentrecords.conversion.infrastructure.persistence.StudentProfileRepository;
import zw.ac.uz.emhare.studentrecords.conversion.infrastructure.persistence.StudentProgrammeEnrolmentRepository;
import zw.ac.uz.emhare.studentrecords.conversion.infrastructure.persistence.StudentStatusEventRepository;
import zw.ac.uz.emhare.studentrecords.lifecycle.domain.model.StudentLifecycleChangeRequest;
import zw.ac.uz.emhare.studentrecords.lifecycle.domain.model.StudentLifecycleRequestStatus;
import zw.ac.uz.emhare.studentrecords.lifecycle.domain.model.StudentLifecycleRequestType;
import zw.ac.uz.emhare.studentrecords.lifecycle.infrastructure.persistence.StudentLifecycleChangeRequestRepository;

/**
 * @author Tinashe K
 */
@Service
public class StudentLifecycleService {
  private final StudentProfileRepository studentRepository;
  private final StudentStatusEventRepository statusEventRepository;
  private final StudentLifecycleChangeRequestRepository requestRepository;
  private final Clock clock;
  private final RegisterReader registers;
  private final StudentProgrammeEnrolmentRepository enrolments;

  public StudentLifecycleService(
      RegisterReader registers,
      StudentProfileRepository studentRepository,
      StudentStatusEventRepository statusEventRepository,
      StudentLifecycleChangeRequestRepository requestRepository,
      Clock clock,
      StudentProgrammeEnrolmentRepository enrolments) {
    this.enrolments = enrolments;
    this.studentRepository = studentRepository;
    this.statusEventRepository = statusEventRepository;
    this.requestRepository = requestRepository;
    this.clock = clock;
    this.registers = registers;
  }

  @Transactional(readOnly = true)
  public Page<StudentProfileSummary> listStudents(
      Pageable pageable, Map<String, String> parameters) {
    return registers
        .read(
            StudentProfile.class,
            "from StudentProfile r where r.deletedAt is null",
            Map.of(),
            Map.of(
                "firstName",
                    List.of(
                        "r.firstName",
                        "r.middleNames",
                        "r.lastName",
                        "r.studentNumber",
                        "concat(r.firstName,' ',r.lastName)"),
                "primaryEmail", List.of("r.primaryEmail", "r.primaryPhone"),
                "status", List.of("r.status"),
                "studentType", List.of("r.studentType"),
                "studentNumber", List.of("r.studentNumber")),
            "r.studentNumber",
            parameters,
            pageable)
        .map(StudentProfileSummary::from);
  }

  @Transactional(readOnly = true)
  public StudentProfileSummary student(UUID studentId) {
    return StudentProfileSummary.from(requireStudent(studentId));
  }

  @Transactional(readOnly = true)
  public Page<StudentLifecycleRequestSummary> pendingRequests(Pageable pageable) {
    return requestRepository
        .findAllByRequestStatusAndDeletedAtIsNullOrderByRequestedAtAsc(
            StudentLifecycleRequestStatus.PENDING, pageable)
        .map(StudentLifecycleRequestSummary::from);
  }

  @Transactional(readOnly = true)
  public Page<StudentLifecycleRequestSummary> studentRequests(UUID studentId, Pageable pageable) {
    requireStudent(studentId);
    return requestRepository
        .findAllByStudentIdAndDeletedAtIsNullOrderByRequestedAtDesc(studentId, pageable)
        .map(StudentLifecycleRequestSummary::from);
  }

  @Transactional
  public StudentLifecycleRequestSummary requestStatusChange(
      UUID studentId,
      StudentStatus requestedStatus,
      LocalDate effectiveFrom,
      LocalDate effectiveUntil,
      String reason,
      UUID actorUserId) {
    StudentProfile student = requireStudent(studentId);
    requireNoPendingRequest(studentId, StudentLifecycleRequestType.STATUS_CHANGE);
    return StudentLifecycleRequestSummary.from(
        requestRepository.save(
            StudentLifecycleChangeRequest.statusChange(
                student,
                requestedStatus,
                effectiveFrom,
                effectiveUntil,
                reason,
                actorUserId,
                clock.instant())));
  }

  @Transactional
  public StudentLifecycleRequestSummary requestStudentTypeChange(
      UUID studentId, StudentType requestedStudentType, String reason, UUID actorUserId) {
    StudentProfile student = requireStudent(studentId);
    requireNoPendingRequest(studentId, StudentLifecycleRequestType.STUDENT_TYPE_CHANGE);
    return StudentLifecycleRequestSummary.from(
        requestRepository.save(
            StudentLifecycleChangeRequest.studentTypeChange(
                student, requestedStudentType, reason, actorUserId, clock.instant())));
  }

  @Transactional
  public StudentLifecycleRequestSummary approve(
      UUID requestId, String decisionReason, long expectedVersion, UUID actorUserId) {
    StudentLifecycleChangeRequest request = requireRequest(requestId);
    requireVersion(request.getVersion(), expectedVersion);
    Instant now = clock.instant();
    StudentProfile student = request.getStudent();
    if (request.getRequestType() == StudentLifecycleRequestType.STATUS_CHANGE) {
      StudentStatus previousStatus = student.getStatus();
      var outcome = request.getRequestedStatus();
      if (outcome == StudentStatus.GRADUATED || outcome == StudentStatus.WITHDRAWN) {
        var today = LocalDate.ofInstant(now, java.time.ZoneId.of("Africa/Harare"));
        if (request.getEffectiveFrom() != null && request.getEffectiveFrom().isAfter(today))
          throw new IllegalStateException(
              "Approve programme closure on or after its effective date.");
        enrolments
            .findAllByStudentIdAndDeletedAtIsNullOrderByCommencementDateDesc(student.getId())
            .stream()
            .filter(row -> FurtherStudy.RUNNING.contains(row.getStatus()))
            .forEach(row -> row.closeFor(outcome, request.getReason(), now));
      }
      student.applyStatusChange(
          request.getRequestedStatus(), request.getEffectiveFrom(), request.getEffectiveUntil());
      statusEventRepository.save(
          new StudentStatusEvent(
              student,
              previousStatus,
              request.getRequestedStatus(),
              request.getReason(),
              actorUserId,
              now,
              request.getEffectiveFrom(),
              request.getEffectiveUntil(),
              request.getId()));
    } else {
      student.applyStudentTypeChange(request.getRequestedStudentType());
    }
    request.approveAndApply(actorUserId, decisionReason, now);
    studentRepository.save(student);
    return StudentLifecycleRequestSummary.from(requestRepository.save(request));
  }

  @Transactional
  public StudentLifecycleRequestSummary reject(
      UUID requestId, String decisionReason, long expectedVersion, UUID actorUserId) {
    StudentLifecycleChangeRequest request = requireRequest(requestId);
    requireVersion(request.getVersion(), expectedVersion);
    request.reject(actorUserId, decisionReason, clock.instant());
    return StudentLifecycleRequestSummary.from(requestRepository.save(request));
  }

  private StudentProfile requireStudent(UUID studentId) {
    return studentRepository
        .findByIdAndDeletedAtIsNull(studentId)
        .orElseThrow(() -> new IllegalArgumentException("Student record was not found."));
  }

  private StudentLifecycleChangeRequest requireRequest(UUID requestId) {
    return requestRepository
        .findById(requestId)
        .filter(request -> !request.isDeleted())
        .orElseThrow(() -> new IllegalArgumentException("Lifecycle request was not found."));
  }

  private void requireNoPendingRequest(UUID studentId, StudentLifecycleRequestType requestType) {
    if (requestRepository.existsByStudentIdAndRequestTypeAndRequestStatusAndDeletedAtIsNull(
        studentId, requestType, StudentLifecycleRequestStatus.PENDING)) {
      throw new IllegalStateException(
          "The student already has a pending " + requestType.name().toLowerCase() + " request.");
    }
  }

  private static void requireVersion(long actualVersion, long expectedVersion) {
    if (actualVersion != expectedVersion) {
      throw new IllegalStateException("The lifecycle request changed. Refresh and try again.");
    }
  }
}
