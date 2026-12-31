package zw.ac.uz.emhare.studentrecords.registration.eligibility;

import java.time.Clock;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentProfile;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentProgrammeEnrolment;
import zw.ac.uz.emhare.studentrecords.conversion.infrastructure.persistence.StudentProfileRepository;
import zw.ac.uz.emhare.studentrecords.conversion.infrastructure.persistence.StudentProgrammeEnrolmentRepository;
import zw.ac.uz.emhare.studentrecords.registration.eligibility.api.model.RegistrationEligibilityProjectionRequests.FinancialClearanceProjection;
import zw.ac.uz.emhare.studentrecords.registration.eligibility.api.model.RegistrationEligibilityProjectionRequests.ModuleResultProjection;
import zw.ac.uz.emhare.studentrecords.registration.eligibility.api.model.RegistrationEligibilityProjectionRequests.ProgressionProjection;
import zw.ac.uz.emhare.studentrecords.registration.eligibility.domain.model.StudentFinancialClearanceProjection;
import zw.ac.uz.emhare.studentrecords.registration.eligibility.domain.model.StudentModuleResultProjection;
import zw.ac.uz.emhare.studentrecords.registration.eligibility.domain.model.StudentProgressionProjection;
import zw.ac.uz.emhare.studentrecords.registration.eligibility.infrastructure.persistence.StudentFinancialClearanceProjectionRepository;
import zw.ac.uz.emhare.studentrecords.registration.eligibility.infrastructure.persistence.StudentModuleResultProjectionRepository;
import zw.ac.uz.emhare.studentrecords.registration.eligibility.infrastructure.persistence.StudentProgressionProjectionRepository;

/**
 * Maintains local, versioned projections without transferring source-service ownership. @author
 * Tinashe K
 */
@Service
public class RegistrationEligibilityProjectionService {
  private final StudentProfileRepository students;
  private final StudentProgrammeEnrolmentRepository enrolments;
  private final StudentModuleResultProjectionRepository results;
  private final StudentProgressionProjectionRepository progressions;
  private final StudentFinancialClearanceProjectionRepository clearances;
  private final Clock clock;

  public RegistrationEligibilityProjectionService(
      StudentProfileRepository students,
      StudentProgrammeEnrolmentRepository enrolments,
      StudentModuleResultProjectionRepository results,
      StudentProgressionProjectionRepository progressions,
      StudentFinancialClearanceProjectionRepository clearances,
      Clock clock) {
    this.students = students;
    this.enrolments = enrolments;
    this.results = results;
    this.progressions = progressions;
    this.clearances = clearances;
    this.clock = clock;
  }

  @Transactional
  public StudentModuleResultProjection project(ModuleResultProjection command) {
    StudentModuleResultProjection projection =
        results
            .findBySourceResultIdAndDeletedAtIsNull(command.sourceResultId())
            .orElseGet(
                () ->
                    new StudentModuleResultProjection(
                        requireStudent(command.studentId()),
                        command.moduleId(),
                        command.curriculumModuleId(),
                        command.moduleCode(),
                        command.mark(),
                        command.passed(),
                        command.sourceResultId(),
                        command.sourceVersion(),
                        command.publishedAt() == null ? clock.instant() : command.publishedAt()));
    if (projection.getId() != null) {
      projection.update(
          command.moduleCode(),
          command.mark(),
          command.passed(),
          command.sourceVersion(),
          command.publishedAt() == null ? clock.instant() : command.publishedAt());
    }
    return results.save(projection);
  }

  @Transactional
  public void supersedeResult(UUID sourceResultId, UUID newerSourceResultId, java.time.Instant at) {
    if (sourceResultId == null) return;
    StudentModuleResultProjection previous =
        results
            .findBySourceResultIdAndDeletedAtIsNull(sourceResultId)
            .orElseThrow(
                () ->
                    new IllegalStateException(
                        "The superseded result projection has not been received yet."));
    previous.supersede(newerSourceResultId, at == null ? clock.instant() : at);
  }

  @Transactional
  public StudentProgressionProjection project(ProgressionProjection command) {
    StudentProgrammeEnrolment enrolment = requireEnrolment(command.programmeEnrolmentId());
    requireOwnership(command.studentId(), enrolment);
    StudentProgressionProjection projection =
        progressions
            .findBySourceDecisionIdAndDeletedAtIsNull(command.sourceDecisionId())
            .orElseGet(
                () ->
                    new StudentProgressionProjection(
                        enrolment.getStudent(),
                        enrolment,
                        command.fromStage(),
                        command.allowedStage(),
                        command.decisionCode(),
                        command.progressionAllowed(),
                        command.sourceDecisionId(),
                        command.sourceVersion(),
                        command.decidedAt() == null ? clock.instant() : command.decidedAt()));
    if (projection.getId() != null) {
      projection.update(
          command.fromStage(),
          command.allowedStage(),
          command.decisionCode(),
          command.progressionAllowed(),
          command.sourceVersion(),
          command.decidedAt() == null ? clock.instant() : command.decidedAt());
    }
    return progressions.save(projection);
  }

  @Transactional
  public StudentFinancialClearanceProjection project(FinancialClearanceProjection command) {
    return project(command, null);
  }

  @Transactional
  public StudentFinancialClearanceProjection project(
      FinancialClearanceProjection command, UUID requestEventId) {
    StudentProgrammeEnrolment enrolment = requireEnrolment(command.programmeEnrolmentId());
    requireOwnership(command.studentId(), enrolment);
    StudentFinancialClearanceProjection projection =
        clearances
            .findBySourceClearanceIdAndDeletedAtIsNull(command.sourceClearanceId())
            .orElseGet(
                () ->
                    new StudentFinancialClearanceProjection(
                        enrolment.getStudent(),
                        enrolment,
                        command.academicPeriodId(),
                        command.cleared(),
                        command.clearanceCode(),
                        command.reason(),
                        command.sourceClearanceId(),
                        command.sourceVersion(),
                        command.checkedAt() == null ? clock.instant() : command.checkedAt()));
    if (projection.getId() != null) {
      projection.update(
          command.cleared(),
          command.clearanceCode(),
          command.reason(),
          command.sourceVersion(),
          command.checkedAt() == null ? clock.instant() : command.checkedAt());
    }
    projection.associateRequest(requestEventId);
    return clearances.save(projection);
  }

  @Transactional(readOnly = true)
  public StudentFinancialClearanceProjection clearanceForRequest(
      UUID studentId, UUID enrolmentId, UUID periodId, UUID requestId) {
    return clearances
        .findByStudentIdAndProgrammeEnrolmentIdAndAcademicPeriodIdAndRequestEventIdAndDeletedAtIsNull(
            studentId, enrolmentId, periodId, requestId)
        .orElse(null);
  }

  @Transactional(readOnly = true)
  public List<StudentModuleResultProjection> passedResults(UUID studentId, UUID moduleId) {
    return results
        .findAllByStudentIdAndModuleIdAndPassedTrueAndSupersededBySourceResultIdIsNullAndDeletedAtIsNullOrderByPublishedAtDesc(
            studentId, moduleId);
  }

  @Transactional(readOnly = true)
  public StudentProgressionProjection latestProgression(UUID studentId, UUID enrolmentId) {
    return progressions
        .findFirstByStudentIdAndProgrammeEnrolmentIdAndDeletedAtIsNullOrderByDecidedAtDesc(
            studentId, enrolmentId)
        .orElse(null);
  }

  @Transactional(readOnly = true)
  public StudentFinancialClearanceProjection latestClearance(
      UUID studentId, UUID enrolmentId, UUID academicPeriodId) {
    return clearances
        .findFirstByStudentIdAndProgrammeEnrolmentIdAndAcademicPeriodIdAndDeletedAtIsNullOrderByCheckedAtDesc(
            studentId, enrolmentId, academicPeriodId)
        .orElse(null);
  }

  private StudentProfile requireStudent(UUID studentId) {
    return students
        .findByIdAndDeletedAtIsNull(studentId)
        .orElseThrow(() -> new IllegalArgumentException("Student was not found."));
  }

  private StudentProgrammeEnrolment requireEnrolment(UUID enrolmentId) {
    return enrolments
        .findByIdAndDeletedAtIsNull(enrolmentId)
        .orElseThrow(() -> new IllegalArgumentException("Programme enrolment was not found."));
  }

  private void requireOwnership(UUID studentId, StudentProgrammeEnrolment enrolment) {
    if (!enrolment.getStudent().getId().equals(studentId)) {
      throw new IllegalArgumentException("Programme enrolment does not belong to the student.");
    }
  }
}
