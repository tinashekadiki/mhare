package zw.ac.uz.emhare.studentrecords.transfer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentProfile;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentProgrammeEnrolment;
import zw.ac.uz.emhare.studentrecords.transfer.domain.model.ProgrammeTransferDecision;
import zw.ac.uz.emhare.studentrecords.transfer.domain.model.ProgrammeTransferRequest;

/**
 * @author Tinashe K
 */
class ProgrammeTransferRequestTest {

  @Test
  void preservesMakerCheckerAndAppliesOnlyWithCreatedHistoricalSuccessor() {
    StudentProfile student = mock(StudentProfile.class);
    StudentProgrammeEnrolment source = mock(StudentProgrammeEnrolment.class);
    UUID studentId = UUID.randomUUID();
    UUID sourceProgramme = UUID.randomUUID();
    UUID requester = UUID.randomUUID();
    when(student.getId()).thenReturn(studentId);
    when(source.getStudent()).thenReturn(student);
    when(source.isActive()).thenReturn(true);
    when(source.getProgrammeId()).thenReturn(sourceProgramme);
    ProgrammeTransferRequest request = request(student, source, requester);

    assertThrows(
        IllegalStateException.class,
        () -> request.reject(requester, "Self approval is forbidden.", Instant.now()));

    request.advanceTo(ProgrammeTransferDecision.Stage.REGISTRY_FINAL_APPROVAL);
    StudentProgrammeEnrolment successor = mock(StudentProgrammeEnrolment.class);
    UUID checker = UUID.randomUUID();
    request.approveAndApply(
        checker, "Equivalence evidence was independently verified.", Instant.now(), successor);

    assertEquals(ProgrammeTransferRequest.Status.APPLIED, request.getStatus());
    assertSame(successor, request.getCreatedEnrolment());
  }

  @Test
  void transferDecisionPreventsRequesterFromApprovingAnyStage() {
    StudentProfile student = mock(StudentProfile.class);
    StudentProgrammeEnrolment source = mock(StudentProgrammeEnrolment.class);
    UUID requester = UUID.randomUUID();
    UUID studentId = UUID.randomUUID();
    when(student.getId()).thenReturn(studentId);
    when(source.getStudent()).thenReturn(student);
    when(source.isActive()).thenReturn(true);
    when(source.getProgrammeId()).thenReturn(UUID.randomUUID());
    ProgrammeTransferRequest request = request(student, source, requester);
    ProgrammeTransferDecision decision =
        new ProgrammeTransferDecision(
            request,
            ProgrammeTransferDecision.Stage.CURRENT_DEPARTMENT_REVIEW,
            1,
            ProgrammeTransferService.DEPARTMENT_DECIDE,
            false);

    assertThrows(
        IllegalStateException.class,
        () ->
            decision.decide(
                true, requester, "The department supports this transfer.", "{}", Instant.now()));
  }

  @Test
  void constructorRequiresAnActiveOwnedSourceAndDifferentProgrammeExceptForSpecialisation() {
    StudentProfile student = student();
    StudentProgrammeEnrolment source = source(student, true, UUID.randomUUID());
    assertThrows(IllegalArgumentException.class, () -> request(null, source, UUID.randomUUID()));
    assertThrows(
        IllegalArgumentException.class,
        () -> request(student, source(student, false, UUID.randomUUID()), UUID.randomUUID()));
    assertThrows(
        IllegalArgumentException.class, () -> request(student(), source, UUID.randomUUID()));

    UUID programmeId = UUID.randomUUID();
    StudentProgrammeEnrolment sameProgrammeSource = source(student, true, programmeId);
    assertThrows(
        IllegalArgumentException.class,
        () ->
            request(
                student,
                sameProgrammeSource,
                UUID.randomUUID(),
                programmeId,
                ProgrammeTransferRequest.Kind.PROGRAMME_CHANGE,
                null,
                "A sufficiently detailed programme transfer reason."));
    ProgrammeTransferRequest specialisation =
        request(
            student,
            sameProgrammeSource,
            UUID.randomUUID(),
            programmeId,
            ProgrammeTransferRequest.Kind.SPECIALISATION_CHANGE,
            "  Data Science  ",
            "A sufficiently detailed specialisation reason.");
    assertEquals("Data Science", specialisation.getRequestedSpecialisation());
  }

  @Test
  void constructorNormalizesOptionalEvidenceAndRejectsInvalidRequiredTextAndReason() {
    StudentProfile student = student();
    StudentProgrammeEnrolment source = source(student, true, UUID.randomUUID());
    ProgrammeTransferRequest normalized =
        request(
            student,
            source,
            UUID.randomUUID(),
            UUID.randomUUID(),
            ProgrammeTransferRequest.Kind.INTERNAL_TRANSFER,
            " ",
            "  Student meets the documented transfer requirements.  ",
            null,
            "  BCS  ");
    assertNull(normalized.getRequestedSpecialisation());
    assertEquals("{}", normalized.getEquivalenceEvidenceJson());
    assertEquals("BCS", normalized.getTargetProgrammeCode());
    assertEquals("Student meets the documented transfer requirements.", normalized.getReason());

    assertThrows(
        IllegalArgumentException.class,
        () ->
            request(
                student,
                source,
                UUID.randomUUID(),
                UUID.randomUUID(),
                ProgrammeTransferRequest.Kind.INTERNAL_TRANSFER,
                null,
                "short"));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            request(
                student,
                source,
                UUID.randomUUID(),
                UUID.randomUUID(),
                ProgrammeTransferRequest.Kind.INTERNAL_TRANSFER,
                null,
                "A sufficiently detailed transfer reason.",
                "{}",
                " "));
  }

  @Test
  void advancesRejectsAndPreventsFurtherDecisionsAfterTerminalStatus() {
    StudentProfile student = student();
    StudentProgrammeEnrolment source = source(student, true, UUID.randomUUID());
    UUID requester = UUID.randomUUID();
    ProgrammeTransferRequest request = request(student, source, requester);
    request.advanceTo(ProgrammeTransferDecision.Stage.TARGET_DEPARTMENT_REVIEW);
    assertEquals(ProgrammeTransferRequest.Status.IN_REVIEW, request.getStatus());
    assertEquals(
        ProgrammeTransferDecision.Stage.TARGET_DEPARTMENT_REVIEW,
        request.getCurrentDecisionStage());
    UUID checker = UUID.randomUUID();
    Instant decidedAt = Instant.parse("2026-09-02T10:00:00Z");
    request.reject(checker, "  Required equivalence was not established.  ", decidedAt);
    assertEquals(ProgrammeTransferRequest.Status.REJECTED, request.getStatus());
    assertEquals(checker, request.getDecidedByUserId());
    assertEquals(decidedAt, request.getDecidedAt());
    assertEquals("Required equivalence was not established.", request.getDecisionReason());
    assertNull(request.getCurrentDecisionStage());
    assertThrows(
        IllegalStateException.class,
        () -> request.advanceTo(ProgrammeTransferDecision.Stage.CURRENT_FACULTY_APPROVAL));
    assertThrows(
        IllegalStateException.class,
        () -> request.reject(UUID.randomUUID(), "Another decision", decidedAt));
  }

  @Test
  void applicationRequiresFinalStageIndependentMakerAndSuccessor() {
    StudentProfile student = student();
    StudentProgrammeEnrolment source = source(student, true, UUID.randomUUID());
    UUID requester = UUID.randomUUID();
    ProgrammeTransferRequest request = request(student, source, requester);
    StudentProgrammeEnrolment successor = mock(StudentProgrammeEnrolment.class);
    assertThrows(
        IllegalStateException.class,
        () ->
            request.approveAndApply(
                UUID.randomUUID(), "Evidence verified", Instant.now(), successor));
    request.advanceTo(ProgrammeTransferDecision.Stage.REGISTRY_FINAL_APPROVAL);
    assertThrows(
        IllegalStateException.class,
        () -> request.approveAndApply(requester, "Evidence verified", Instant.now(), successor));
    assertThrows(
        NullPointerException.class,
        () -> request.approveAndApply(UUID.randomUUID(), "Evidence verified", Instant.now(), null));
    assertEquals(ProgrammeTransferRequest.Status.IN_REVIEW, request.getStatus());
  }

  @Test
  void transferDecisionValidatesRouteAndRecordsApproveRejectAndSkipOutcomes() {
    StudentProfile student = student();
    ProgrammeTransferRequest request =
        request(student, source(student, true, UUID.randomUUID()), UUID.randomUUID());
    assertThrows(
        IllegalArgumentException.class,
        () ->
            new ProgrammeTransferDecision(
                request,
                ProgrammeTransferDecision.Stage.CURRENT_DEPARTMENT_REVIEW,
                0,
                "CAPABILITY",
                false));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            new ProgrammeTransferDecision(
                request, ProgrammeTransferDecision.Stage.CURRENT_DEPARTMENT_REVIEW, 1, " ", false));
    ProgrammeTransferDecision skipped =
        new ProgrammeTransferDecision(
            request,
            ProgrammeTransferDecision.Stage.TARGET_DEPARTMENT_REVIEW,
            2,
            "CAPABILITY",
            true);
    assertEquals(ProgrammeTransferDecision.Status.SKIPPED, skipped.getStatus());
    assertThrows(
        IllegalStateException.class,
        () -> skipped.decide(true, UUID.randomUUID(), "Skipped", "{}", Instant.now()));

    ProgrammeTransferDecision approved =
        new ProgrammeTransferDecision(
            request,
            ProgrammeTransferDecision.Stage.CURRENT_DEPARTMENT_REVIEW,
            1,
            " CAPABILITY ",
            false);
    UUID actor = UUID.randomUUID();
    Instant decidedAt = Instant.parse("2026-09-02T10:00:00Z");
    approved.decide(true, actor, "  Evidence approved.  ", null, decidedAt);
    assertEquals(ProgrammeTransferDecision.Status.APPROVED, approved.getStatus());
    assertEquals("CAPABILITY", approved.getRequiredCapability());
    assertEquals(actor, approved.getDecisionByUserId());
    assertEquals("Evidence approved.", approved.getDecisionReason());
    assertEquals("{}", approved.getEvidenceJson());
    assertEquals(decidedAt, approved.getDecisionAt());

    ProgrammeTransferDecision rejected =
        new ProgrammeTransferDecision(
            request,
            ProgrammeTransferDecision.Stage.CURRENT_FACULTY_APPROVAL,
            3,
            "CAPABILITY",
            false);
    rejected.decide(false, actor, "Evidence rejected", "{\"minutes\":true}", decidedAt);
    assertEquals(ProgrammeTransferDecision.Status.REJECTED, rejected.getStatus());
    assertTrue(rejected.getEvidenceJson().contains("minutes"));
  }

  @Test
  void failedDecisionValidationLeavesTheStagePending() {
    StudentProfile student = student();
    ProgrammeTransferRequest request =
        request(student, source(student, true, UUID.randomUUID()), UUID.randomUUID());
    ProgrammeTransferDecision decision =
        new ProgrammeTransferDecision(
            request,
            ProgrammeTransferDecision.Stage.CURRENT_DEPARTMENT_REVIEW,
            1,
            "CAPABILITY",
            false);
    assertThrows(
        IllegalStateException.class,
        () -> decision.decide(true, null, "Evidence", "{}", Instant.now()));
    assertThrows(
        IllegalArgumentException.class,
        () -> decision.decide(true, UUID.randomUUID(), " ", "{}", Instant.now()));
    assertEquals(ProgrammeTransferDecision.Status.PENDING, decision.getStatus());
    assertThrows(
        NullPointerException.class,
        () -> decision.decide(true, UUID.randomUUID(), "Evidence", "{}", null));
    assertEquals(ProgrammeTransferDecision.Status.PENDING, decision.getStatus());
  }

  private ProgrammeTransferRequest request(
      StudentProfile student, StudentProgrammeEnrolment source, UUID requester) {
    return request(
        student,
        source,
        requester,
        UUID.randomUUID(),
        ProgrammeTransferRequest.Kind.INTERNAL_TRANSFER,
        null,
        "Student meets the transfer requirements.");
  }

  private ProgrammeTransferRequest request(
      StudentProfile student,
      StudentProgrammeEnrolment source,
      UUID requester,
      UUID targetProgrammeId,
      ProgrammeTransferRequest.Kind kind,
      String specialisation,
      String reason) {
    return request(
        student, source, requester, targetProgrammeId, kind, specialisation, reason, "{}", "BCS");
  }

  private ProgrammeTransferRequest request(
      StudentProfile student,
      StudentProgrammeEnrolment source,
      UUID requester,
      UUID targetProgrammeId,
      ProgrammeTransferRequest.Kind kind,
      String specialisation,
      String reason,
      String evidence,
      String targetCode) {
    return new ProgrammeTransferRequest(
        student,
        source,
        targetProgrammeId,
        UUID.randomUUID(),
        targetCode,
        "Computer Science",
        UUID.randomUUID(),
        "Current Department",
        UUID.randomUUID(),
        "Target Department",
        UUID.randomUUID(),
        "Current Faculty",
        UUID.randomUUID(),
        "Target Faculty",
        false,
        kind,
        specialisation,
        LocalDate.of(2026, 9, 3),
        evidence,
        reason,
        requester,
        Instant.now());
  }

  private StudentProfile student() {
    StudentProfile student = mock(StudentProfile.class);
    when(student.getId()).thenReturn(UUID.randomUUID());
    return student;
  }

  private StudentProgrammeEnrolment source(
      StudentProfile student, boolean active, UUID programmeId) {
    StudentProgrammeEnrolment source = mock(StudentProgrammeEnrolment.class);
    when(source.getStudent()).thenReturn(student);
    when(source.isActive()).thenReturn(active);
    when(source.getProgrammeId()).thenReturn(programmeId);
    return source;
  }
}
