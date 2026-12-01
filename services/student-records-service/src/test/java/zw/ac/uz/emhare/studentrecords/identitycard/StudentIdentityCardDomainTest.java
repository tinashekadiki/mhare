package zw.ac.uz.emhare.studentrecords.identitycard;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentProfile;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentProgrammeEnrolment;
import zw.ac.uz.emhare.studentrecords.identitycard.domain.model.StudentIdentityCard;
import zw.ac.uz.emhare.studentrecords.identitycard.domain.model.StudentIdentityCardStatus;

/** Identity-card lifecycle state-machine and atomic validation. @author Tinashe K */
class StudentIdentityCardDomainTest {
  private static final Instant NOW = Instant.parse("2026-09-02T08:00:00Z");

  @Test
  void constructorRejectsMissingInactiveOrInvalidIssueEvidence() {
    StudentProfile student = student(true);
    StudentProgrammeEnrolment enrolment = enrolment(true);
    assertThrows(
        IllegalArgumentException.class,
        () -> card(null, enrolment, 1, LocalDate.now(), LocalDate.now()));
    assertThrows(
        IllegalArgumentException.class,
        () -> card(student, null, 1, LocalDate.now(), LocalDate.now()));
    assertThrows(
        IllegalStateException.class,
        () -> card(student(false), enrolment, 1, LocalDate.now(), LocalDate.now()));
    assertThrows(
        IllegalStateException.class,
        () -> card(student, enrolment(false), 1, LocalDate.now(), LocalDate.now()));
    assertThrows(
        IllegalArgumentException.class,
        () -> card(student, enrolment, 0, LocalDate.now(), LocalDate.now()));
    assertThrows(
        IllegalArgumentException.class, () -> card(student, enrolment, 1, null, LocalDate.now()));
    assertThrows(
        IllegalArgumentException.class, () -> card(student, enrolment, 1, LocalDate.now(), null));
    assertThrows(
        IllegalArgumentException.class,
        () -> card(student, enrolment, 1, LocalDate.now(), LocalDate.now().minusDays(1)));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            new StudentIdentityCard(
                student,
                enrolment,
                " ",
                "Faculty",
                1,
                "first issue",
                UUID.randomUUID(),
                NOW,
                LocalDate.now(),
                LocalDate.now().plusYears(1)));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            new StudentIdentityCard(
                student,
                enrolment,
                "SCI",
                null,
                1,
                "first issue",
                UUID.randomUUID(),
                NOW,
                LocalDate.now(),
                LocalDate.now().plusYears(1)));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            new StudentIdentityCard(
                student,
                enrolment,
                "SCI",
                "Faculty",
                1,
                " ",
                UUID.randomUUID(),
                NOW,
                LocalDate.now(),
                LocalDate.now().plusYears(1)));
  }

  @Test
  void issueAndGenerationTransitionsRejectWrongStateOrMissingEvidence() {
    StudentIdentityCard card = validCard();
    assertThrows(IllegalArgumentException.class, () -> card.markIssued(null, NOW));
    assertThrows(IllegalArgumentException.class, () -> card.markIssued(UUID.randomUUID(), null));
    card.markGenerating();
    assertThrows(IllegalStateException.class, card::markGenerating);
    UUID documentId = UUID.randomUUID();
    card.markIssued(documentId, NOW);
    assertEquals(StudentIdentityCardStatus.ISSUED, card.getStatus());
    assertEquals(documentId, card.getGeneratedDocumentId());
    assertThrows(IllegalStateException.class, () -> card.markIssued(UUID.randomUUID(), NOW));
  }

  @Test
  void unavailableReplacementExpiryCancellationAndReprintEnforceTheirStatesAtomically() {
    StudentIdentityCard issued = issuedCard();
    assertThrows(
        IllegalArgumentException.class,
        () ->
            issued.reportUnavailable(
                StudentIdentityCardStatus.EXPIRED, "reason", UUID.randomUUID()));
    assertThrows(
        IllegalArgumentException.class,
        () -> issued.reportUnavailable(StudentIdentityCardStatus.LOST, "reason", null));
    assertThrows(
        IllegalArgumentException.class,
        () -> issued.reportUnavailable(StudentIdentityCardStatus.LOST, " ", UUID.randomUUID()));
    assertEquals(StudentIdentityCardStatus.ISSUED, issued.getStatus());
    issued.reportUnavailable(StudentIdentityCardStatus.STOLEN, "Stolen", UUID.randomUUID());
    assertThrows(IllegalArgumentException.class, () -> issued.markReplaced(" "));
    assertEquals(StudentIdentityCardStatus.STOLEN, issued.getStatus());
    issued.markReplaced("Replacement approved");
    assertThrows(IllegalStateException.class, () -> issued.markReplaced("again"));

    StudentIdentityCard expiring = issuedCard();
    assertThrows(IllegalStateException.class, () -> expiring.expire(null));
    expiring.expire(NOW);
    assertEquals(StudentIdentityCardStatus.EXPIRED, expiring.getStatus());
    assertThrows(IllegalStateException.class, () -> expiring.expire(NOW));

    StudentIdentityCard cancelling = validCard();
    assertThrows(IllegalArgumentException.class, () -> cancelling.cancel("reason", null));
    assertThrows(IllegalArgumentException.class, () -> cancelling.cancel(" ", UUID.randomUUID()));
    assertEquals(StudentIdentityCardStatus.REQUESTED, cancelling.getStatus());
    cancelling.cancel("Cancelled", UUID.randomUUID());
    assertThrows(IllegalStateException.class, () -> cancelling.cancel("again", UUID.randomUUID()));

    StudentIdentityCard reprint = validCard();
    assertThrows(
        IllegalStateException.class,
        () -> reprint.requireIssuedForReprint("reason", UUID.randomUUID()));
    reprint.markIssued(UUID.randomUUID(), NOW);
    assertThrows(
        IllegalArgumentException.class, () -> reprint.requireIssuedForReprint("reason", null));
    assertThrows(
        IllegalArgumentException.class,
        () -> reprint.requireIssuedForReprint(" ", UUID.randomUUID()));
    reprint.requireIssuedForReprint("damaged", UUID.randomUUID());
  }

  @Test
  void cardholderNameNormalisesAbsentMiddleNames() {
    StudentIdentityCard card = validCard();
    assertEquals("Tariro Moyo", card.getCardholderName());
    assertEquals("SCI", card.getAcademicUnitCode());
  }

  private StudentIdentityCard issuedCard() {
    StudentIdentityCard card = validCard();
    card.markIssued(UUID.randomUUID(), NOW);
    return card;
  }

  private StudentIdentityCard validCard() {
    return card(
        student(true), enrolment(true), 1, LocalDate.of(2026, 9, 2), LocalDate.of(2030, 9, 2));
  }

  private StudentIdentityCard card(
      StudentProfile student,
      StudentProgrammeEnrolment enrolment,
      int version,
      LocalDate issued,
      LocalDate expires) {
    return new StudentIdentityCard(
        student,
        enrolment,
        "SCI",
        "Faculty of Science",
        version,
        "First issue",
        UUID.randomUUID(),
        NOW,
        issued,
        expires);
  }

  private StudentProfile student(boolean active) {
    StudentProfile student = mock(StudentProfile.class);
    when(student.isActive()).thenReturn(active);
    when(student.getStudentNumber()).thenReturn("R260001A");
    when(student.getFirstName()).thenReturn("Tariro");
    when(student.getMiddleNames()).thenReturn(null);
    when(student.getLastName()).thenReturn("Moyo");
    return student;
  }

  private StudentProgrammeEnrolment enrolment(boolean active) {
    StudentProgrammeEnrolment enrolment = mock(StudentProgrammeEnrolment.class);
    when(enrolment.isActive()).thenReturn(active);
    when(enrolment.getProgrammeId()).thenReturn(UUID.randomUUID());
    when(enrolment.getProgrammeVersionId()).thenReturn(UUID.randomUUID());
    when(enrolment.getProgrammeCode()).thenReturn("BSC");
    when(enrolment.getProgrammeName()).thenReturn("Science");
    return enrolment;
  }
}
