package zw.ac.uz.emhare.studentrecords.lifecycle;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import zw.ac.uz.emhare.common.messaging.AcceptedOfferReadyForConversionEvent;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentProfile;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentStatus;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentType;
import zw.ac.uz.emhare.studentrecords.lifecycle.domain.model.StudentLifecycleChangeRequest;
import zw.ac.uz.emhare.studentrecords.lifecycle.domain.model.StudentLifecycleRequestStatus;
import zw.ac.uz.emhare.studentrecords.lifecycle.domain.model.StudentLifecycleRequestType;

/**
 * @author Tinashe K
 */
class StudentLifecycleChangeRequestTest {
  private static final Instant REQUESTED_AT = Instant.parse("2027-02-01T10:00:00Z");
  private static final Instant DECIDED_AT = Instant.parse("2027-02-01T11:00:00Z");

  @Test
  void appliesAStatusChangeOnlyAfterAnIndependentDecision() {
    StudentProfile student = student();
    student.activate(REQUESTED_AT.minusSeconds(60));
    UUID requester = UUID.randomUUID();
    UUID approver = UUID.randomUUID();
    LocalDate effectiveFrom = LocalDate.of(2027, 2, 2);
    LocalDate effectiveUntil = LocalDate.of(2027, 7, 31);

    StudentLifecycleChangeRequest request =
        StudentLifecycleChangeRequest.statusChange(
            student,
            StudentStatus.DEFERRED,
            effectiveFrom,
            effectiveUntil,
            "Approved study break.",
            requester,
            REQUESTED_AT);

    assertEquals(StudentLifecycleRequestType.STATUS_CHANGE, request.getRequestType());
    assertEquals(StudentLifecycleRequestStatus.PENDING, request.getRequestStatus());
    assertThrows(
        IllegalStateException.class,
        () -> request.approveAndApply(requester, "Self approval", DECIDED_AT));

    student.applyStatusChange(
        request.getRequestedStatus(), request.getEffectiveFrom(), request.getEffectiveUntil());
    request.approveAndApply(approver, "Evidence and dates verified.", DECIDED_AT);

    assertEquals(StudentStatus.DEFERRED, student.getStatus());
    assertEquals(effectiveFrom, student.getStatusEffectiveFrom());
    assertEquals(effectiveUntil, student.getStatusEffectiveUntil());
    assertEquals(StudentLifecycleRequestStatus.APPLIED, request.getRequestStatus());
    assertEquals(approver, request.getDecidedByUserId());
    assertEquals(DECIDED_AT, request.getAppliedAt());
    assertThrows(
        IllegalStateException.class,
        () -> request.reject(UUID.randomUUID(), "Too late", DECIDED_AT.plusSeconds(60)));
  }

  @Test
  void validatesStudentTypeAndStatusEffectivity() {
    StudentProfile student = student();
    UUID requester = UUID.randomUUID();

    assertThrows(
        IllegalArgumentException.class,
        () ->
            StudentLifecycleChangeRequest.statusChange(
                student,
                StudentStatus.SUSPENDED,
                LocalDate.of(2027, 8, 1),
                LocalDate.of(2027, 7, 31),
                "Invalid dates",
                requester,
                REQUESTED_AT));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            StudentLifecycleChangeRequest.studentTypeChange(
                student, null, "Missing type", requester, REQUESTED_AT));

    StudentLifecycleChangeRequest request =
        StudentLifecycleChangeRequest.studentTypeChange(
            student,
            StudentType.BLOCK_RELEASE,
            "Employer-supported block release.",
            requester,
            REQUESTED_AT);
    student.applyStudentTypeChange(request.getRequestedStudentType());
    request.approveAndApply(UUID.randomUUID(), "Employment evidence verified.", DECIDED_AT);

    assertEquals(StudentType.BLOCK_RELEASE, student.getStudentType());
    assertNull(request.getRequestedStatus());
  }

  @Test
  void rejectsEveryIncompleteOrUngovernedLifecycleCommandVariant() {
    StudentProfile student = student();
    UUID requester = UUID.randomUUID();

    assertThrows(
        IllegalArgumentException.class,
        () ->
            StudentLifecycleChangeRequest.statusChange(
                student, null, null, null, "Reason", requester, REQUESTED_AT));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            StudentLifecycleChangeRequest.statusChange(
                student,
                StudentStatus.PROVISIONING,
                null,
                null,
                "Reason",
                requester,
                REQUESTED_AT));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            StudentLifecycleChangeRequest.studentTypeChange(
                null, StudentType.REGULAR, "Reason", requester, REQUESTED_AT));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            StudentLifecycleChangeRequest.studentTypeChange(
                student, StudentType.REGULAR, "Reason", null, REQUESTED_AT));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            StudentLifecycleChangeRequest.studentTypeChange(
                student, StudentType.REGULAR, "Reason", requester, null));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            StudentLifecycleChangeRequest.studentTypeChange(
                student, StudentType.REGULAR, null, requester, REQUESTED_AT));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            StudentLifecycleChangeRequest.studentTypeChange(
                student, StudentType.REGULAR, " ", requester, REQUESTED_AT));

    StudentLifecycleChangeRequest openStart =
        StudentLifecycleChangeRequest.statusChange(
            student,
            StudentStatus.ACTIVE,
            null,
            LocalDate.of(2027, 7, 31),
            "Open start",
            requester,
            REQUESTED_AT);
    StudentLifecycleChangeRequest openEnd =
        StudentLifecycleChangeRequest.statusChange(
            student,
            StudentStatus.ACTIVE,
            LocalDate.of(2027, 2, 1),
            null,
            "Open end",
            requester,
            REQUESTED_AT);
    assertEquals(StudentLifecycleRequestStatus.PENDING, openStart.getRequestStatus());
    assertEquals(StudentLifecycleRequestStatus.PENDING, openEnd.getRequestStatus());

    StudentLifecycleChangeRequest decision =
        StudentLifecycleChangeRequest.studentTypeChange(
            student, StudentType.PART_TIME, "Valid request", requester, REQUESTED_AT);
    assertThrows(
        IllegalArgumentException.class,
        () -> decision.approveAndApply(null, "Decision", DECIDED_AT));
    assertThrows(
        IllegalArgumentException.class, () -> decision.reject(UUID.randomUUID(), "Decision", null));
    assertThrows(
        IllegalArgumentException.class, () -> decision.reject(UUID.randomUUID(), null, DECIDED_AT));
    assertThrows(
        IllegalArgumentException.class, () -> decision.reject(UUID.randomUUID(), " ", DECIDED_AT));
  }

  @Test
  void letsAStudentMaintainPermittedContactAndWellbeingDetails() {
    StudentProfile student = student();

    student.updateContactAndWellbeing(
        " +263 77 100 2000 ",
        "PO Box MP 167",
        "630 Churchill Avenue",
        "Tariro Moyo",
        "Parent",
        "+263 77 300 4000",
        "tariro@example.test",
        "Tariro Moyo",
        "Parent",
        "+263 77 300 4000",
        "tariro@example.test",
        "Harare",
        "Asthma inhaler carried by student");

    assertEquals("+263 77 100 2000", student.getPrimaryPhone());
    assertEquals("Tariro Moyo", student.getEmergencyContactName());
    assertEquals("Harare", student.getNextOfKinAddress());
    assertEquals("Asthma inhaler carried by student", student.getMedicalInformation());
  }

  private StudentProfile student() {
    return new StudentProfile(
        "STU-2027-0000001",
        new AcceptedOfferReadyForConversionEvent(
            UUID.randomUUID(),
            AcceptedOfferReadyForConversionEvent.CURRENT_SCHEMA_VERSION,
            REQUESTED_AT,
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
  }
}
