package zw.ac.uz.emhare.studentrecords.registration.eligibility;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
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
 * @author Tinashe K
 */
class RegistrationEligibilityProjectionServiceTest {
  private static final Instant NOW = Instant.parse("2027-02-01T10:00:00Z");

  private StudentProfileRepository students;
  private StudentProgrammeEnrolmentRepository enrolments;
  private StudentModuleResultProjectionRepository results;
  private StudentProgressionProjectionRepository progressions;
  private StudentFinancialClearanceProjectionRepository clearances;
  private RegistrationEligibilityProjectionService service;

  @BeforeEach
  void setUp() {
    students = mock(StudentProfileRepository.class);
    enrolments = mock(StudentProgrammeEnrolmentRepository.class);
    results = mock(StudentModuleResultProjectionRepository.class);
    progressions = mock(StudentProgressionProjectionRepository.class);
    clearances = mock(StudentFinancialClearanceProjectionRepository.class);
    service =
        new RegistrationEligibilityProjectionService(
            students,
            enrolments,
            results,
            progressions,
            clearances,
            Clock.fixed(NOW, ZoneOffset.UTC));
    when(results.save(any(StudentModuleResultProjection.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));
    when(progressions.save(any(StudentProgressionProjection.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));
    when(clearances.save(any(StudentFinancialClearanceProjection.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));
  }

  @Test
  void projectModuleResult_shouldCreateAndUpdateTheSameSourceFact() {
    StudentProfile student = student();
    UUID moduleId = UUID.randomUUID();
    UUID curriculumModuleId = UUID.randomUUID();
    UUID sourceResultId = UUID.randomUUID();
    when(students.findByIdAndDeletedAtIsNull(student.getId())).thenReturn(Optional.of(student));
    when(results.findBySourceResultIdAndDeletedAtIsNull(sourceResultId))
        .thenReturn(Optional.empty());

    StudentModuleResultProjection created =
        service.project(
            new ModuleResultProjection(
                student.getId(),
                moduleId,
                curriculumModuleId,
                "CSC101",
                BigDecimal.valueOf(65),
                true,
                sourceResultId,
                1,
                null));
    assertEquals(NOW, created.getPublishedAt());
    ReflectionTestUtils.setField(created, "id", UUID.randomUUID());
    when(results.findBySourceResultIdAndDeletedAtIsNull(sourceResultId))
        .thenReturn(Optional.of(created));
    Instant updatedAt = NOW.plusSeconds(60);

    StudentModuleResultProjection updated =
        service.project(
            new ModuleResultProjection(
                student.getId(),
                moduleId,
                curriculumModuleId,
                "CSC101A",
                BigDecimal.valueOf(70),
                true,
                sourceResultId,
                2,
                updatedAt));

    assertEquals("CSC101A", updated.getModuleCode());
    assertEquals(BigDecimal.valueOf(70), updated.getMark());
    assertEquals(2, updated.getSourceVersion());
    assertEquals(updatedAt, updated.getPublishedAt());
  }

  @Test
  void supersedeResult_shouldIgnoreMissingIdentifierAndGovernReceivedFacts() {
    UUID sourceResultId = UUID.randomUUID();
    UUID successorId = UUID.randomUUID();
    StudentModuleResultProjection previous =
        new StudentModuleResultProjection(
            student(),
            UUID.randomUUID(),
            null,
            "CSC101",
            BigDecimal.valueOf(65),
            true,
            sourceResultId,
            1,
            NOW.minusSeconds(60));

    service.supersedeResult(null, successorId, null);
    when(results.findBySourceResultIdAndDeletedAtIsNull(sourceResultId))
        .thenReturn(Optional.of(previous));
    service.supersedeResult(sourceResultId, successorId, null);

    assertEquals(successorId, previous.getSupersededBySourceResultId());
    assertEquals(NOW, previous.getSupersededAt());
    assertEquals(
        "The superseded result projection has not been received yet.",
        assertThrows(
                IllegalStateException.class,
                () -> service.supersedeResult(UUID.randomUUID(), successorId, NOW))
            .getMessage());
  }

  @Test
  void projectProgression_shouldCreateAndUpdateOwnedEnrolmentFact() {
    StudentProfile student = student();
    StudentProgrammeEnrolment enrolment = enrolment(student);
    UUID sourceDecisionId = UUID.randomUUID();
    when(enrolments.findByIdAndDeletedAtIsNull(enrolment.getId()))
        .thenReturn(Optional.of(enrolment));
    when(progressions.findBySourceDecisionIdAndDeletedAtIsNull(sourceDecisionId))
        .thenReturn(Optional.empty());

    StudentProgressionProjection created =
        service.project(
            new ProgressionProjection(
                student.getId(),
                enrolment.getId(),
                1,
                2,
                "PROGRESS",
                true,
                sourceDecisionId,
                1,
                null));
    ReflectionTestUtils.setField(created, "id", UUID.randomUUID());
    when(progressions.findBySourceDecisionIdAndDeletedAtIsNull(sourceDecisionId))
        .thenReturn(Optional.of(created));

    StudentProgressionProjection updated =
        service.project(
            new ProgressionProjection(
                student.getId(),
                enrolment.getId(),
                2,
                2,
                "REPEAT_STAGE",
                false,
                sourceDecisionId,
                2,
                NOW.plusSeconds(60)));

    assertEquals(2, updated.getFromStage());
    assertEquals("REPEAT_STAGE", updated.getDecisionCode());
    assertEquals(false, updated.isProgressionAllowed());
  }

  @Test
  void projectFinancialClearance_shouldCreateAndUpdateOwnedFinanceFact() {
    StudentProfile student = student();
    StudentProgrammeEnrolment enrolment = enrolment(student);
    UUID periodId = UUID.randomUUID();
    UUID sourceClearanceId = UUID.randomUUID();
    when(enrolments.findByIdAndDeletedAtIsNull(enrolment.getId()))
        .thenReturn(Optional.of(enrolment));
    when(clearances.findBySourceClearanceIdAndDeletedAtIsNull(sourceClearanceId))
        .thenReturn(Optional.empty());

    StudentFinancialClearanceProjection created =
        service.project(
            new FinancialClearanceProjection(
                student.getId(),
                enrolment.getId(),
                periodId,
                false,
                "BALANCE_DUE",
                "Outstanding balance remains.",
                sourceClearanceId,
                1,
                null));
    ReflectionTestUtils.setField(created, "id", UUID.randomUUID());
    when(clearances.findBySourceClearanceIdAndDeletedAtIsNull(sourceClearanceId))
        .thenReturn(Optional.of(created));

    StudentFinancialClearanceProjection updated =
        service.project(
            new FinancialClearanceProjection(
                student.getId(),
                enrolment.getId(),
                periodId,
                true,
                "CLEARED",
                "USD balance is within policy.",
                sourceClearanceId,
                2,
                NOW.plusSeconds(60)));

    assertEquals(true, updated.isCleared());
    var requestId = UUID.randomUUID();
    updated.associateRequest(requestId);
    updated.associateRequest(requestId);
    assertThrows(IllegalStateException.class, () -> updated.associateRequest(UUID.randomUUID()));
    when(clearances
            .findByStudentIdAndProgrammeEnrolmentIdAndAcademicPeriodIdAndRequestEventIdAndDeletedAtIsNull(
                student.getId(), enrolment.getId(), periodId, requestId))
        .thenReturn(Optional.of(updated));
    assertEquals(
        updated,
        service.clearanceForRequest(student.getId(), enrolment.getId(), periodId, requestId));
    assertEquals("CLEARED", updated.getClearanceCode());
    assertEquals(2, updated.getSourceVersion());
  }

  @Test
  void projectionQueries_shouldReturnLatestOrNullWithoutChangingOwnership() {
    UUID studentId = UUID.randomUUID();
    UUID moduleId = UUID.randomUUID();
    UUID enrolmentId = UUID.randomUUID();
    UUID periodId = UUID.randomUUID();
    StudentModuleResultProjection result = mock(StudentModuleResultProjection.class);
    StudentProgressionProjection progression = mock(StudentProgressionProjection.class);
    StudentFinancialClearanceProjection clearance = mock(StudentFinancialClearanceProjection.class);
    when(results
            .findAllByStudentIdAndModuleIdAndPassedTrueAndSupersededBySourceResultIdIsNullAndDeletedAtIsNullOrderByPublishedAtDesc(
                studentId, moduleId))
        .thenReturn(List.of(result));
    when(progressions
            .findFirstByStudentIdAndProgrammeEnrolmentIdAndDeletedAtIsNullOrderByDecidedAtDesc(
                studentId, enrolmentId))
        .thenReturn(Optional.of(progression));
    when(clearances
            .findFirstByStudentIdAndProgrammeEnrolmentIdAndAcademicPeriodIdAndDeletedAtIsNullOrderByCheckedAtDesc(
                studentId, enrolmentId, periodId))
        .thenReturn(Optional.of(clearance));

    assertEquals(List.of(result), service.passedResults(studentId, moduleId));
    assertEquals(progression, service.latestProgression(studentId, enrolmentId));
    assertEquals(clearance, service.latestClearance(studentId, enrolmentId, periodId));

    when(progressions
            .findFirstByStudentIdAndProgrammeEnrolmentIdAndDeletedAtIsNullOrderByDecidedAtDesc(
                studentId, enrolmentId))
        .thenReturn(Optional.empty());
    when(clearances
            .findFirstByStudentIdAndProgrammeEnrolmentIdAndAcademicPeriodIdAndDeletedAtIsNullOrderByCheckedAtDesc(
                studentId, enrolmentId, periodId))
        .thenReturn(Optional.empty());
    assertNull(service.latestProgression(studentId, enrolmentId));
    assertNull(service.latestClearance(studentId, enrolmentId, periodId));
  }

  @Test
  void missingStudentEnrolmentAndOwnershipMismatch_shouldFailClosed() {
    UUID unknownStudentId = UUID.randomUUID();
    UUID unknownEnrolmentId = UUID.randomUUID();
    when(students.findByIdAndDeletedAtIsNull(unknownStudentId)).thenReturn(Optional.empty());
    assertEquals(
        "Student was not found.",
        assertThrows(
                IllegalArgumentException.class,
                () ->
                    service.project(
                        new ModuleResultProjection(
                            unknownStudentId,
                            UUID.randomUUID(),
                            null,
                            "CSC101",
                            null,
                            false,
                            UUID.randomUUID(),
                            1,
                            NOW)))
            .getMessage());

    when(enrolments.findByIdAndDeletedAtIsNull(unknownEnrolmentId)).thenReturn(Optional.empty());
    assertEquals(
        "Programme enrolment was not found.",
        assertThrows(
                IllegalArgumentException.class,
                () ->
                    service.project(
                        new ProgressionProjection(
                            unknownStudentId,
                            unknownEnrolmentId,
                            1,
                            1,
                            "HOLD",
                            false,
                            UUID.randomUUID(),
                            1,
                            NOW)))
            .getMessage());

    StudentProgrammeEnrolment otherStudentEnrolment = enrolment(student());
    when(enrolments.findByIdAndDeletedAtIsNull(otherStudentEnrolment.getId()))
        .thenReturn(Optional.of(otherStudentEnrolment));
    assertEquals(
        "Programme enrolment does not belong to the student.",
        assertThrows(
                IllegalArgumentException.class,
                () ->
                    service.project(
                        new FinancialClearanceProjection(
                            unknownStudentId,
                            otherStudentEnrolment.getId(),
                            UUID.randomUUID(),
                            false,
                            "NO_ACCOUNT",
                            "Account is missing.",
                            UUID.randomUUID(),
                            1,
                            NOW)))
            .getMessage());
    verify(clearances, org.mockito.Mockito.never()).save(any());
  }

  private static StudentProgrammeEnrolment enrolment(StudentProfile student) {
    StudentProgrammeEnrolment enrolment = mock(StudentProgrammeEnrolment.class);
    when(enrolment.getId()).thenReturn(UUID.randomUUID());
    when(enrolment.getStudent()).thenReturn(student);
    return enrolment;
  }

  private static StudentProfile student() {
    StudentProfile student = mock(StudentProfile.class);
    when(student.getId()).thenReturn(UUID.randomUUID());
    return student;
  }
}
