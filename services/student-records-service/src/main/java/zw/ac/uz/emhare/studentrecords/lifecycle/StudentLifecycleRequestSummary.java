package zw.ac.uz.emhare.studentrecords.lifecycle;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentStatus;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentType;
import zw.ac.uz.emhare.studentrecords.lifecycle.domain.model.StudentLifecycleChangeRequest;
import zw.ac.uz.emhare.studentrecords.lifecycle.domain.model.StudentLifecycleRequestStatus;
import zw.ac.uz.emhare.studentrecords.lifecycle.domain.model.StudentLifecycleRequestType;

/**
 * @author Tinashe K
 */
public record StudentLifecycleRequestSummary(
    UUID id,
    UUID studentId,
    String studentNumber,
    String studentName,
    StudentLifecycleRequestType requestType,
    StudentStatus requestedStatus,
    StudentType requestedStudentType,
    LocalDate effectiveFrom,
    LocalDate effectiveUntil,
    String reason,
    StudentLifecycleRequestStatus requestStatus,
    UUID requestedByUserId,
    Instant requestedAt,
    UUID decidedByUserId,
    Instant decidedAt,
    String decisionReason,
    Instant appliedAt,
    long version) {

  static StudentLifecycleRequestSummary from(StudentLifecycleChangeRequest request) {
    var student = request.getStudent();
    return new StudentLifecycleRequestSummary(
        request.getId(),
        student.getId(),
        student.getStudentNumber(),
        String.join(
                " ",
                student.getFirstName(),
                student.getMiddleNames() == null ? "" : student.getMiddleNames(),
                student.getLastName())
            .replaceAll("\\s+", " ")
            .trim(),
        request.getRequestType(),
        request.getRequestedStatus(),
        request.getRequestedStudentType(),
        request.getEffectiveFrom(),
        request.getEffectiveUntil(),
        request.getReason(),
        request.getRequestStatus(),
        request.getRequestedByUserId(),
        request.getRequestedAt(),
        request.getDecidedByUserId(),
        request.getDecidedAt(),
        request.getDecisionReason(),
        request.getAppliedAt(),
        request.getVersion());
  }
}
