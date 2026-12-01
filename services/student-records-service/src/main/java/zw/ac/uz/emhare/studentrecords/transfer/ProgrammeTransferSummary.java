package zw.ac.uz.emhare.studentrecords.transfer;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import zw.ac.uz.emhare.studentrecords.transfer.domain.model.ProgrammeTransferDecision;
import zw.ac.uz.emhare.studentrecords.transfer.domain.model.ProgrammeTransferRequest;

/**
 * @author Tinashe K
 */
public record ProgrammeTransferSummary(
    UUID id,
    UUID studentId,
    String studentNumber,
    UUID sourceEnrolmentId,
    String sourceProgrammeCode,
    String sourceProgrammeName,
    UUID targetProgrammeId,
    UUID targetProgrammeVersionId,
    String targetProgrammeCode,
    String targetProgrammeName,
    UUID sourceAcademicUnitId,
    String sourceAcademicUnitName,
    UUID targetAcademicUnitId,
    String targetAcademicUnitName,
    UUID sourceFacultyId,
    String sourceFacultyName,
    UUID targetFacultyId,
    String targetFacultyName,
    boolean sameFaculty,
    ProgrammeTransferRequest.Kind transferKind,
    String requestedSpecialisation,
    LocalDate effectiveDate,
    String equivalenceEvidenceJson,
    ProgrammeTransferRequest.Status status,
    ProgrammeTransferDecision.Stage currentDecisionStage,
    String reason,
    UUID requestedByUserId,
    Instant requestedAt,
    UUID decidedByUserId,
    Instant decidedAt,
    String decisionReason,
    UUID createdEnrolmentId,
    Instant appliedAt,
    List<ProgrammeTransferDecisionSummary> decisions,
    long version) {}
