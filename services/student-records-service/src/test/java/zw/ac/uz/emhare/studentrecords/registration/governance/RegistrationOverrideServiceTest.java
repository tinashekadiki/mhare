package zw.ac.uz.emhare.studentrecords.registration.governance;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.util.ReflectionTestUtils;
import zw.ac.uz.emhare.common.persistence.RegisterReader;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentProfile;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentProgrammeEnrolment;
import zw.ac.uz.emhare.studentrecords.conversion.infrastructure.persistence.StudentProfileRepository;
import zw.ac.uz.emhare.studentrecords.conversion.infrastructure.persistence.StudentProgrammeEnrolmentRepository;
import zw.ac.uz.emhare.studentrecords.registration.governance.api.model.RegistrationGovernanceRequests.RequestOverride;
import zw.ac.uz.emhare.studentrecords.registration.governance.domain.model.RegistrationOverride;
import zw.ac.uz.emhare.studentrecords.registration.governance.domain.model.RegistrationOverrideScopeType;
import zw.ac.uz.emhare.studentrecords.registration.governance.domain.model.RegistrationOverrideStatus;
import zw.ac.uz.emhare.studentrecords.registration.governance.infrastructure.persistence.RegistrationOverrideRepository;

/**
 * @author Tinashe K
 */
class RegistrationOverrideServiceTest {
  private final RegisterReader registers = mock(RegisterReader.class);
  private static final Instant NOW = Instant.parse("2027-02-01T10:00:00Z");
  private RegistrationOverrideRepository repository;
  private StudentProfileRepository students;
  private StudentProgrammeEnrolmentRepository enrolments;
  private RegistrationOverrideService service;

  @BeforeEach
  void setUp() {
    repository = mock(RegistrationOverrideRepository.class);
    students = mock(StudentProfileRepository.class);
    enrolments = mock(StudentProgrammeEnrolmentRepository.class);
    service =
        new RegistrationOverrideService(
            registers, repository, students, enrolments, Clock.fixed(NOW, ZoneOffset.UTC));
    when(repository.saveAndFlush(any(RegistrationOverride.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));
  }

  @Test
  void request_shouldVerifyOwnershipAndExposeTheGovernedOverride() {
    StudentProfile student = student();
    StudentProgrammeEnrolment enrolment = enrolment(student);
    UUID actor = UUID.randomUUID();
    when(students.findByIdAndDeletedAtIsNull(student.getId())).thenReturn(Optional.of(student));
    when(enrolments.findByIdAndDeletedAtIsNull(enrolment.getId()))
        .thenReturn(Optional.of(enrolment));

    var result = service.request(command(student, enrolment), actor);

    assertEquals(student.getStudentNumber(), result.studentNumber());
    assertEquals("Ada Lovelace", result.studentName());
    assertEquals("BCS", result.programmeCode());
    assertEquals(RegistrationOverrideStatus.REQUESTED, result.status());
    assertEquals(actor, result.requestedByUserId());
    assertEquals(NOW, result.requestedAt());
  }

  @Test
  void approveAndReject_shouldEnforceVersionAndCaptureIndependentDecisions() {
    RegistrationOverride approved = override(UUID.randomUUID());
    RegistrationOverride rejected = override(UUID.randomUUID());
    when(repository.findByIdAndDeletedAtIsNull(approved.getId())).thenReturn(Optional.of(approved));
    when(repository.findByIdAndDeletedAtIsNull(rejected.getId())).thenReturn(Optional.of(rejected));

    var approval =
        service.approve(approved.getId(), 0, "Exceptional access verified.", UUID.randomUUID());
    var rejection =
        service.reject(rejected.getId(), 0, "Evidence was insufficient.", UUID.randomUUID());

    assertEquals(RegistrationOverrideStatus.APPROVED, approval.status());
    assertEquals("Exceptional access verified.", approval.decisionReason());
    assertEquals(RegistrationOverrideStatus.REJECTED, rejection.status());
    assertEquals("Evidence was insufficient.", rejection.decisionReason());

    RegistrationOverride stale = override(UUID.randomUUID());
    when(repository.findByIdAndDeletedAtIsNull(stale.getId())).thenReturn(Optional.of(stale));
    assertThrows(
        IllegalStateException.class,
        () -> service.approve(stale.getId(), 1, "Approved.", UUID.randomUUID()));
  }

  @Test
  void findUsable_shouldSelectOnlyAnApprovedMatchingUnexpiredOverride() {
    RegistrationOverride requested = override(UUID.randomUUID());
    RegistrationOverride approved = override(UUID.randomUUID());
    approved.approve(UUID.randomUUID(), "Approved.", NOW.minusSeconds(60));
    UUID studentId = approved.getStudent().getId();
    UUID enrolmentId = approved.getProgrammeEnrolment().getId();
    UUID periodId = approved.getAcademicPeriodId();
    when(repository
            .findAllByStudentIdAndProgrammeEnrolmentIdAndAcademicPeriodIdAndRuleCodeIgnoreCaseAndStatusAndDeletedAtIsNullOrderByRequestedAtDesc(
                studentId,
                enrolmentId,
                periodId,
                RegistrationOverrideService.REGISTRATION_WINDOW_RULE,
                RegistrationOverrideStatus.APPROVED))
        .thenReturn(List.of(requested, approved));

    assertEquals(
        approved.getId(),
        service
            .findUsable(
                studentId,
                enrolmentId,
                periodId,
                RegistrationOverrideService.REGISTRATION_WINDOW_RULE,
                null)
            .orElseThrow()
            .getId());
  }

  @Test
  void consume_shouldLockAndExhaustTheApprovedOverride() {
    RegistrationOverride override = override(UUID.randomUUID());
    override.approve(UUID.randomUUID(), "Approved.", NOW.minusSeconds(60));
    when(repository.findByIdForUpdate(override.getId())).thenReturn(Optional.of(override));

    RegistrationOverride consumed =
        service.consume(
            override.getId(),
            RegistrationOverrideService.REGISTRATION_WINDOW_RULE,
            null,
            UUID.randomUUID());

    assertEquals(RegistrationOverrideStatus.CONSUMED, consumed.getStatus());
    assertEquals(1, consumed.getConsumedUses());
  }

  @Test
  void missingRecords_shouldFailClosed() {
    UUID unknown = UUID.randomUUID();
    assertEquals(
        "Student was not found.",
        assertThrows(
                IllegalArgumentException.class,
                () ->
                    service.request(
                        new RequestOverride(
                            unknown,
                            UUID.randomUUID(),
                            UUID.randomUUID(),
                            "REGISTRATION_WINDOW",
                            null,
                            RegistrationOverrideScopeType.REGISTRATION,
                            null,
                            NOW.minusSeconds(60),
                            NOW.plusSeconds(3600),
                            1,
                            "Late registration evidence.",
                            "{}"),
                        UUID.randomUUID()))
            .getMessage());
    assertEquals(
        "Registration override was not found.",
        assertThrows(
                IllegalArgumentException.class,
                () -> service.consume(unknown, "REGISTRATION_WINDOW", null, UUID.randomUUID()))
            .getMessage());
  }

  @Test
  void list_shouldReturnPaginatedSummaries() {
    PageRequest page = PageRequest.of(0, 25);
    RegistrationOverride override = override(UUID.randomUUID());
    when(registers.read(
            eq(RegistrationOverride.class),
            any(),
            any(),
            any(),
            any(),
            eq(Map.of("search", "Ada")),
            eq(page)))
        .thenReturn(new PageImpl<>(List.of(override), page, 1));

    var result = service.list(page, Map.of("search", "Ada"));

    assertEquals(1, result.getTotalElements());
    assertTrue(result.getContent().getFirst().studentName().contains("Ada"));
  }

  private static RequestOverride command(
      StudentProfile student, StudentProgrammeEnrolment enrolment) {
    return new RequestOverride(
        student.getId(),
        enrolment.getId(),
        UUID.randomUUID(),
        RegistrationOverrideService.REGISTRATION_WINDOW_RULE,
        null,
        RegistrationOverrideScopeType.REGISTRATION,
        null,
        NOW.minusSeconds(60),
        NOW.plusSeconds(3600),
        1,
        "Late registration evidence.",
        "{\"documentId\":\"evidence\"}");
  }

  private static RegistrationOverride override(UUID requester) {
    StudentProfile student = student();
    StudentProgrammeEnrolment enrolment = enrolment(student);
    RegistrationOverride override =
        new RegistrationOverride(
            student,
            enrolment,
            UUID.randomUUID(),
            RegistrationOverrideService.REGISTRATION_WINDOW_RULE,
            null,
            RegistrationOverrideScopeType.REGISTRATION,
            null,
            NOW.minusSeconds(3600),
            NOW.plusSeconds(3600),
            1,
            "Late registration evidence.",
            "{}",
            requester,
            NOW.minusSeconds(7200));
    ReflectionTestUtils.setField(override, "id", UUID.randomUUID());
    return override;
  }

  private static StudentProgrammeEnrolment enrolment(StudentProfile student) {
    StudentProgrammeEnrolment enrolment = mock(StudentProgrammeEnrolment.class);
    when(enrolment.getId()).thenReturn(UUID.randomUUID());
    when(enrolment.getStudent()).thenReturn(student);
    when(enrolment.getProgrammeCode()).thenReturn("BCS");
    return enrolment;
  }

  private static StudentProfile student() {
    StudentProfile student = mock(StudentProfile.class);
    when(student.getId()).thenReturn(UUID.randomUUID());
    when(student.getStudentNumber()).thenReturn("R270001A");
    when(student.getFirstName()).thenReturn("Ada");
    when(student.getLastName()).thenReturn("Lovelace");
    return student;
  }
}
