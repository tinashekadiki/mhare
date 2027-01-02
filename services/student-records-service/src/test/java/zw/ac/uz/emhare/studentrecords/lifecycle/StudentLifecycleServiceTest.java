package zw.ac.uz.emhare.studentrecords.lifecycle;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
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
import zw.ac.uz.emhare.common.messaging.AcceptedOfferReadyForConversionEvent;
import zw.ac.uz.emhare.common.persistence.RegisterReader;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.ProgrammeEnrolmentStatus;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentProfile;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentProgrammeEnrolment;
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
class StudentLifecycleServiceTest {
  private final RegisterReader registers = mock(RegisterReader.class);
  private static final Instant NOW = Instant.parse("2027-02-01T10:00:00Z");

  private StudentProfileRepository students;
  private StudentStatusEventRepository statusEvents;
  private StudentLifecycleChangeRequestRepository requests;
  private StudentLifecycleService service;
  private final StudentProgrammeEnrolmentRepository enrolments =
      mock(StudentProgrammeEnrolmentRepository.class);

  @BeforeEach
  void setUp() {
    students = mock(StudentProfileRepository.class);
    statusEvents = mock(StudentStatusEventRepository.class);
    requests = mock(StudentLifecycleChangeRequestRepository.class);
    service =
        new StudentLifecycleService(
            registers,
            students,
            statusEvents,
            requests,
            Clock.fixed(NOW, ZoneOffset.UTC),
            enrolments);
    when(requests.save(any(StudentLifecycleChangeRequest.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));
    when(students.save(any(StudentProfile.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));
  }

  @Test
  void listAndLoadStudents_shouldMapGovernedProfileFields() {
    StudentProfile student = activeStudent();
    student.updateContactAndWellbeing(
        "+263771002000",
        "PO Box 1",
        "Mount Pleasant",
        "Tariro Parent",
        "Parent",
        "+263771003000",
        "parent@example.test",
        "Tariro Parent",
        "Parent",
        "+263771003000",
        "parent@example.test",
        "Harare",
        "Carries an inhaler");
    UUID photoId = UUID.randomUUID();
    student.linkVerifiedPhoto(photoId);
    PageRequest pageable = PageRequest.of(0, 20);
    when(registers.read(
            eq(StudentProfile.class),
            any(),
            any(),
            any(),
            any(),
            eq(Map.of("search", "Ada")),
            eq(pageable)))
        .thenReturn(new PageImpl<>(List.of(student), pageable, 1));
    when(students.findByIdAndDeletedAtIsNull(student.getId())).thenReturn(Optional.of(student));

    var listed = service.listStudents(pageable, Map.of("search", "Ada")).getContent().getFirst();
    var loaded = service.student(student.getId());

    assertEquals("STU-2027-0000001", listed.studentNumber());
    assertEquals(StudentStatus.ACTIVE, listed.status());
    assertEquals("Carries an inhaler", loaded.medicalInformation());
    assertEquals(photoId, loaded.photoDocumentId());
  }

  @Test
  void requestQueries_shouldReturnPendingAndStudentHistoryInRepositoryOrder() {
    StudentProfile student = activeStudent();
    StudentLifecycleChangeRequest request = statusRequest(student, UUID.randomUUID());
    PageRequest pageable = PageRequest.of(0, 10);
    when(students.findByIdAndDeletedAtIsNull(student.getId())).thenReturn(Optional.of(student));
    when(requests.findAllByRequestStatusAndDeletedAtIsNullOrderByRequestedAtAsc(
            StudentLifecycleRequestStatus.PENDING, pageable))
        .thenReturn(new PageImpl<>(List.of(request), pageable, 1));
    when(requests.findAllByStudentIdAndDeletedAtIsNullOrderByRequestedAtDesc(
            student.getId(), pageable))
        .thenReturn(new PageImpl<>(List.of(request), pageable, 1));

    var pending = service.pendingRequests(pageable).getContent().getFirst();
    var history = service.studentRequests(student.getId(), pageable).getContent().getFirst();

    assertEquals(StudentLifecycleRequestType.STATUS_CHANGE, pending.requestType());
    assertEquals("Tariro Moyo", pending.studentName());
    assertEquals(request.getId(), history.id());
  }

  @Test
  void requestChanges_shouldPersistStatusAndStudentTypeCommands() {
    StudentProfile student = activeStudent();
    UUID requester = UUID.randomUUID();
    when(students.findByIdAndDeletedAtIsNull(student.getId())).thenReturn(Optional.of(student));
    when(requests.existsByStudentIdAndRequestTypeAndRequestStatusAndDeletedAtIsNull(
            any(), any(), any()))
        .thenReturn(false);

    var statusRequest =
        service.requestStatusChange(
            student.getId(),
            StudentStatus.DEFERRED,
            LocalDate.of(2027, 2, 2),
            LocalDate.of(2027, 7, 31),
            "Approved study break request.",
            requester);
    var typeRequest =
        service.requestStudentTypeChange(
            student.getId(),
            StudentType.BLOCK_RELEASE,
            "Employer-supported block release.",
            requester);

    assertEquals(StudentStatus.DEFERRED, statusRequest.requestedStatus());
    assertEquals(StudentType.BLOCK_RELEASE, typeRequest.requestedStudentType());
    assertEquals(NOW, statusRequest.requestedAt());
    verify(requests, times(2)).save(any(StudentLifecycleChangeRequest.class));
  }

  @Test
  void approveStatusChange_shouldApplyStudentAndWriteStatusEvent() {
    StudentProfile student = activeStudent();
    UUID requester = UUID.randomUUID();
    UUID approver = UUID.randomUUID();
    StudentLifecycleChangeRequest request = statusRequest(student, requester);
    when(requests.findById(request.getId())).thenReturn(Optional.of(request));

    var result = service.approve(request.getId(), "Dates and evidence verified.", 0, approver);

    assertEquals(StudentLifecycleRequestStatus.APPLIED, result.requestStatus());
    assertEquals(StudentStatus.DEFERRED, student.getStatus());
    assertEquals(approver, result.decidedByUserId());
    verify(statusEvents).save(any(StudentStatusEvent.class));
    verify(students).save(student);
  }

  @Test
  void approveStudentTypeChange_shouldApplyTypeWithoutStatusEvent() {
    StudentProfile student = activeStudent();
    UUID requester = UUID.randomUUID();
    UUID approver = UUID.randomUUID();
    StudentLifecycleChangeRequest request =
        StudentLifecycleChangeRequest.studentTypeChange(
            student,
            StudentType.PART_TIME,
            "Approved part-time study arrangement.",
            requester,
            NOW.minusSeconds(60));
    ReflectionTestUtils.setField(request, "id", UUID.randomUUID());
    when(requests.findById(request.getId())).thenReturn(Optional.of(request));

    var result = service.approve(request.getId(), "Arrangement verified.", 0, approver);

    assertEquals(StudentType.PART_TIME, student.getStudentType());
    assertEquals(StudentLifecycleRequestStatus.APPLIED, result.requestStatus());
    verify(statusEvents, never()).save(any());
  }

  @Test
  void reject_shouldPreserveStudentAndCaptureIndependentDecision() {
    StudentProfile student = activeStudent();
    StudentLifecycleChangeRequest request = statusRequest(student, UUID.randomUUID());
    UUID decisionMaker = UUID.randomUUID();
    when(requests.findById(request.getId())).thenReturn(Optional.of(request));

    var result = service.reject(request.getId(), "Evidence was insufficient.", 0, decisionMaker);

    assertEquals(StudentLifecycleRequestStatus.REJECTED, result.requestStatus());
    assertEquals(StudentStatus.ACTIVE, student.getStatus());
    assertEquals("Evidence was insufficient.", result.decisionReason());
    assertNull(result.appliedAt());
  }

  @Test
  void missingDuplicateDeletedAndStaleRecords_shouldFailClosed() {
    UUID unknown = UUID.randomUUID();
    when(students.findByIdAndDeletedAtIsNull(unknown)).thenReturn(Optional.empty());
    assertEquals(
        "Student record was not found.",
        assertThrows(IllegalArgumentException.class, () -> service.student(unknown)).getMessage());

    StudentProfile student = activeStudent();
    when(students.findByIdAndDeletedAtIsNull(student.getId())).thenReturn(Optional.of(student));
    when(requests.existsByStudentIdAndRequestTypeAndRequestStatusAndDeletedAtIsNull(
            student.getId(),
            StudentLifecycleRequestType.STATUS_CHANGE,
            StudentLifecycleRequestStatus.PENDING))
        .thenReturn(true);
    assertThrows(
        IllegalStateException.class,
        () ->
            service.requestStatusChange(
                student.getId(),
                StudentStatus.SUSPENDED,
                null,
                null,
                "Disciplinary review.",
                UUID.randomUUID()));

    StudentLifecycleChangeRequest stale = statusRequest(student, UUID.randomUUID());
    when(requests.findById(stale.getId())).thenReturn(Optional.of(stale));
    assertEquals(
        "The lifecycle request changed. Refresh and try again.",
        assertThrows(
                IllegalStateException.class,
                () -> service.reject(stale.getId(), "Rejected.", 1, UUID.randomUUID()))
            .getMessage());

    stale.markDeleted(UUID.randomUUID());
    assertEquals(
        "Lifecycle request was not found.",
        assertThrows(
                IllegalArgumentException.class,
                () -> service.reject(stale.getId(), "Rejected.", 0, UUID.randomUUID()))
            .getMessage());
  }

  private static StudentLifecycleChangeRequest statusRequest(
      StudentProfile student, UUID requester) {
    StudentLifecycleChangeRequest request =
        StudentLifecycleChangeRequest.statusChange(
            student,
            StudentStatus.DEFERRED,
            LocalDate.of(2027, 2, 2),
            LocalDate.of(2027, 7, 31),
            "Approved study break request.",
            requester,
            NOW.minusSeconds(60));
    ReflectionTestUtils.setField(request, "id", UUID.randomUUID());
    return request;
  }

  @org.junit.jupiter.params.ParameterizedTest
  @org.junit.jupiter.params.provider.EnumSource(
      value = StudentStatus.class,
      names = {"GRADUATED", "WITHDRAWN"})
  void approvedClosureReleasesOnlyTheCurrentProgramme(StudentStatus target) {
    var student = activeStudent();
    var row =
        new StudentProgrammeEnrolment(student, mock(AcceptedOfferReadyForConversionEvent.class));
    assertThrows(IllegalStateException.class, () -> row.closeFor(target, "Unfinished", NOW));
    row.activate(NOW);
    var request =
        StudentLifecycleChangeRequest.statusChange(
            student,
            target,
            LocalDate.of(2027, 2, 1),
            null,
            "Registry verified programme closure.",
            UUID.randomUUID(),
            NOW);
    var id = UUID.randomUUID();
    ReflectionTestUtils.setField(request, "id", id);
    when(requests.findById(id)).thenReturn(Optional.of(request));
    when(enrolments.findAllByStudentIdAndDeletedAtIsNullOrderByCommencementDateDesc(
            student.getId()))
        .thenReturn(List.of(row));
    service.approve(id, "Approval recorded by Registry.", 0, UUID.randomUUID());
    assertEquals(
        target == StudentStatus.GRADUATED
            ? ProgrammeEnrolmentStatus.COMPLETED
            : ProgrammeEnrolmentStatus.WITHDRAWN,
        row.getStatus());
    assertEquals(LocalDate.of(2027, 2, 1), row.completionDate());
  }

  private static StudentProfile activeStudent() {
    StudentProfile student =
        new StudentProfile(
            "STU-2027-0000001",
            new AcceptedOfferReadyForConversionEvent(
                UUID.randomUUID(),
                AcceptedOfferReadyForConversionEvent.CURRENT_SCHEMA_VERSION,
                NOW.minusSeconds(120),
                UUID.randomUUID(),
                "APP-2027-00001",
                UUID.randomUUID(),
                "OFR-2027-00001",
                UUID.randomUUID(),
                UUID.randomUUID(),
                "APL-2027-00001",
                "LOCAL",
                "Tariro",
                "Moyo",
                "tariro.moyo@example.test",
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                "BACC",
                "Bachelor of Accountancy",
                UUID.randomUUID(),
                LocalDate.of(2027, 8, 16)));
    ReflectionTestUtils.setField(student, "id", UUID.randomUUID());
    student.activate(NOW.minusSeconds(60));
    return student;
  }
}
