package zw.ac.uz.emhare.studentrecords.registration.attempt;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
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
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentProfile;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentProgrammeEnrolment;
import zw.ac.uz.emhare.studentrecords.conversion.infrastructure.persistence.StudentProfileRepository;
import zw.ac.uz.emhare.studentrecords.conversion.infrastructure.persistence.StudentProgrammeEnrolmentRepository;
import zw.ac.uz.emhare.studentrecords.registration.attempt.domain.model.ModuleAttemptRequirement;
import zw.ac.uz.emhare.studentrecords.registration.attempt.infrastructure.persistence.ModuleAttemptRequirementRepository;
import zw.ac.uz.emhare.studentrecords.registration.domain.model.ModuleSelectionSource;
import zw.ac.uz.emhare.studentrecords.registration.domain.model.RegistrationModule;
import zw.ac.uz.emhare.studentrecords.registration.domain.model.RegistrationSession;

/**
 * @author Tinashe K
 */
class ModuleAttemptRequirementServiceTest {
  private static final Instant NOW = Instant.parse("2027-02-01T10:00:00Z");
  private ModuleAttemptRequirementRepository repository;
  private StudentProfileRepository students;
  private StudentProgrammeEnrolmentRepository enrolments;
  private ModuleAttemptRequirementService service;

  @BeforeEach
  void setUp() {
    repository = mock(ModuleAttemptRequirementRepository.class);
    students = mock(StudentProfileRepository.class);
    enrolments = mock(StudentProgrammeEnrolmentRepository.class);
    service =
        new ModuleAttemptRequirementService(
            repository, students, enrolments, Clock.fixed(NOW, ZoneOffset.UTC));
    when(repository.save(any(ModuleAttemptRequirement.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));
  }

  @Test
  void requiredSources_shouldMapRepeatAndCarryForARegistration() {
    StudentProfile student = student();
    StudentProgrammeEnrolment enrolment = enrolment(student);
    UUID periodId = UUID.randomUUID();
    RegistrationSession registration = registration(student, enrolment, periodId);
    ModuleAttemptRequirement repeat =
        requirement(student, enrolment, periodId, "CSC101", ModuleAttemptRequirement.Type.REPEAT);
    ModuleAttemptRequirement carry =
        requirement(student, enrolment, periodId, "CSC201", ModuleAttemptRequirement.Type.CARRY);
    when(repository
            .findAllByStudentIdAndProgrammeEnrolmentIdAndAcademicPeriodIdAndStatusAndDeletedAtIsNull(
                student.getId(),
                enrolment.getId(),
                periodId,
                ModuleAttemptRequirement.Status.REQUIRED))
        .thenReturn(List.of(repeat, carry));

    var sources = service.requiredSources(registration);

    assertEquals(ModuleSelectionSource.REPEAT, sources.get(repeat.getCurriculumModuleId()));
    assertEquals(ModuleSelectionSource.CARRY, sources.get(carry.getCurriculumModuleId()));
  }

  @Test
  void fulfill_shouldRejectAMissingMandatoryModuleAndFulfillACompleteSelection() {
    StudentProfile student = student();
    StudentProgrammeEnrolment enrolment = enrolment(student);
    UUID periodId = UUID.randomUUID();
    RegistrationSession registration = registration(student, enrolment, periodId);
    ModuleAttemptRequirement repeat =
        requirement(student, enrolment, periodId, "CSC101", ModuleAttemptRequirement.Type.REPEAT);
    when(repository
            .findAllByStudentIdAndProgrammeEnrolmentIdAndAcademicPeriodIdAndStatusAndDeletedAtIsNull(
                student.getId(),
                enrolment.getId(),
                periodId,
                ModuleAttemptRequirement.Status.REQUIRED))
        .thenReturn(List.of(repeat));

    assertEquals(
        "Required repeat Module CSC101 is missing.",
        assertThrows(IllegalStateException.class, () -> service.fulfill(registration, List.of()))
            .getMessage());

    RegistrationModule selected = mock(RegistrationModule.class);
    when(selected.getCurriculumModuleId()).thenReturn(repeat.getCurriculumModuleId());
    service.fulfill(registration, List.of(selected));

    assertEquals(ModuleAttemptRequirement.Status.FULFILLED, repeat.getStatus());
  }

  @Test
  void project_shouldBeIdempotentForTheSameResultAndRequirementType() {
    StudentProfile student = student();
    StudentProgrammeEnrolment enrolment = enrolment(student);
    ModuleAttemptRequirement existing =
        requirement(
            student, enrolment, UUID.randomUUID(), "CSC101", ModuleAttemptRequirement.Type.REPEAT);
    UUID sourceResultId = UUID.randomUUID();
    when(repository.findBySourceResultIdAndRequirementTypeAndDeletedAtIsNull(
            sourceResultId, ModuleAttemptRequirement.Type.REPEAT))
        .thenReturn(Optional.of(existing));

    ModuleAttemptRequirement result =
        service.project(
            student.getId(),
            enrolment.getId(),
            UUID.randomUUID(),
            UUID.randomUUID(),
            UUID.randomUUID(),
            "CSC101",
            "Programming",
            BigDecimal.valueOf(12),
            ModuleAttemptRequirement.Type.REPEAT,
            sourceResultId,
            UUID.randomUUID(),
            1);

    assertEquals(existing, result);
    verify(repository, never()).save(any());
  }

  @Test
  void project_shouldVerifyStudentAndEnrolmentBeforeCreatingARequirement() {
    StudentProfile student = student();
    StudentProgrammeEnrolment enrolment = enrolment(student);
    UUID resultId = UUID.randomUUID();
    when(repository.findBySourceResultIdAndRequirementTypeAndDeletedAtIsNull(
            resultId, ModuleAttemptRequirement.Type.CARRY))
        .thenReturn(Optional.empty());
    when(students.findByIdAndDeletedAtIsNull(student.getId())).thenReturn(Optional.of(student));
    when(enrolments.findByIdAndDeletedAtIsNull(enrolment.getId()))
        .thenReturn(Optional.of(enrolment));

    ModuleAttemptRequirement created =
        service.project(
            student.getId(),
            enrolment.getId(),
            UUID.randomUUID(),
            UUID.randomUUID(),
            UUID.randomUUID(),
            "CSC201",
            "Algorithms",
            BigDecimal.valueOf(12),
            ModuleAttemptRequirement.Type.CARRY,
            resultId,
            UUID.randomUUID(),
            2);

    assertEquals("CSC201", created.getModuleCode());
    assertEquals(ModuleAttemptRequirement.Type.CARRY, created.getRequirementType());
  }

  @Test
  void project_shouldFailClosedWhenStudentOrEnrolmentIsMissing() {
    UUID studentId = UUID.randomUUID();
    UUID enrolmentId = UUID.randomUUID();
    UUID resultId = UUID.randomUUID();
    when(repository.findBySourceResultIdAndRequirementTypeAndDeletedAtIsNull(
            resultId, ModuleAttemptRequirement.Type.REPEAT))
        .thenReturn(Optional.empty());
    assertEquals(
        "Student was not found.",
        assertThrows(
                IllegalArgumentException.class,
                () ->
                    service.project(
                        studentId,
                        enrolmentId,
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        "CSC101",
                        "Programming",
                        BigDecimal.TEN,
                        ModuleAttemptRequirement.Type.REPEAT,
                        resultId,
                        null,
                        1))
            .getMessage());

    StudentProfile existingStudent = student();
    when(students.findByIdAndDeletedAtIsNull(studentId)).thenReturn(Optional.of(existingStudent));
    assertEquals(
        "Programme enrolment was not found.",
        assertThrows(
                IllegalArgumentException.class,
                () ->
                    service.project(
                        studentId,
                        enrolmentId,
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        "CSC101",
                        "Programming",
                        BigDecimal.TEN,
                        ModuleAttemptRequirement.Type.REPEAT,
                        resultId,
                        null,
                        1))
            .getMessage());
  }

  private static ModuleAttemptRequirement requirement(
      StudentProfile student,
      StudentProgrammeEnrolment enrolment,
      UUID periodId,
      String code,
      ModuleAttemptRequirement.Type type) {
    return new ModuleAttemptRequirement(
        student,
        enrolment,
        periodId,
        UUID.randomUUID(),
        UUID.randomUUID(),
        code,
        code + " name",
        BigDecimal.valueOf(12),
        type,
        UUID.randomUUID(),
        UUID.randomUUID(),
        1,
        NOW.minusSeconds(60));
  }

  private static RegistrationSession registration(
      StudentProfile student, StudentProgrammeEnrolment enrolment, UUID periodId) {
    RegistrationSession registration = mock(RegistrationSession.class);
    when(registration.getStudent()).thenReturn(student);
    when(registration.getProgrammeEnrolment()).thenReturn(enrolment);
    when(registration.getAcademicPeriodId()).thenReturn(periodId);
    return registration;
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
