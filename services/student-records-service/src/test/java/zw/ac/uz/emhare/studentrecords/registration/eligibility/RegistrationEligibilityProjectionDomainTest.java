package zw.ac.uz.emhare.studentrecords.registration.eligibility;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentProfile;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentProgrammeEnrolment;
import zw.ac.uz.emhare.studentrecords.registration.eligibility.domain.model.StudentFinancialClearanceProjection;
import zw.ac.uz.emhare.studentrecords.registration.eligibility.domain.model.StudentModuleResultProjection;
import zw.ac.uz.emhare.studentrecords.registration.eligibility.domain.model.StudentProgressionProjection;

/**
 * @author Tinashe K
 */
class RegistrationEligibilityProjectionDomainTest {
  @Test
  void rejectsStaleResultFactsAndInvalidMarks() {
    StudentModuleResultProjection projection =
        new StudentModuleResultProjection(
            Mockito.mock(StudentProfile.class),
            UUID.randomUUID(),
            UUID.randomUUID(),
            "CSC101",
            BigDecimal.valueOf(65),
            true,
            UUID.randomUUID(),
            4,
            Instant.parse("2026-08-30T10:00:00Z"));

    assertThrows(
        IllegalStateException.class,
        () ->
            projection.update(
                "CSC101", BigDecimal.valueOf(70), true, 3, Instant.parse("2026-08-31T10:00:00Z")));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            projection.update(
                "CSC101", BigDecimal.valueOf(101), true, 5, Instant.parse("2026-08-31T10:00:00Z")));
    assertThrows(
        IllegalArgumentException.class,
        () -> projection.update("CSC101", BigDecimal.valueOf(-1), true, 5, Instant.now()));
    assertThrows(
        IllegalArgumentException.class,
        () -> projection.update(" ", BigDecimal.TEN, true, 5, Instant.now()));

    UUID successor = UUID.randomUUID();
    projection.supersede(successor, Instant.parse("2026-09-01T10:00:00Z"));
    projection.supersede(successor, Instant.parse("2026-09-01T11:00:00Z"));
    assertEquals(successor, projection.getSupersededBySourceResultId());
    assertThrows(
        IllegalStateException.class,
        () -> projection.supersede(UUID.randomUUID(), Instant.parse("2026-09-01T12:00:00Z")));
  }

  @Test
  void resultProjectionRejectsSelfSupersessionAndMissingRequiredValues() {
    StudentProfile student = Mockito.mock(StudentProfile.class);
    UUID sourceId = UUID.randomUUID();
    StudentModuleResultProjection projection =
        new StudentModuleResultProjection(
            student, UUID.randomUUID(), null, " CSC101 ", null, false, sourceId, 0, Instant.now());
    assertEquals("CSC101", projection.getModuleCode());
    assertThrows(
        IllegalArgumentException.class, () -> projection.supersede(sourceId, Instant.now()));
    assertThrows(
        NullPointerException.class,
        () ->
            new StudentModuleResultProjection(
                null,
                UUID.randomUUID(),
                null,
                "CSC",
                null,
                false,
                UUID.randomUUID(),
                0,
                Instant.now()));
    assertThrows(
        NullPointerException.class,
        () ->
            new StudentModuleResultProjection(
                student, null, null, "CSC", null, false, UUID.randomUUID(), 0, Instant.now()));
  }

  @Test
  void progressionProjectionValidatesStagesTextVersionAndTimestamp() {
    StudentProfile student = Mockito.mock(StudentProfile.class);
    StudentProgrammeEnrolment enrolment = Mockito.mock(StudentProgrammeEnrolment.class);
    StudentProgressionProjection projection =
        new StudentProgressionProjection(
            student, enrolment, 1, 2, " PROCEED ", true, UUID.randomUUID(), 4, Instant.now());
    assertEquals("PROCEED", projection.getDecisionCode());
    assertThrows(
        IllegalStateException.class,
        () -> projection.update(1, 2, "PROCEED", true, 3, Instant.now()));
    assertThrows(
        IllegalArgumentException.class,
        () -> projection.update(0, 2, "PROCEED", true, 5, Instant.now()));
    assertThrows(
        IllegalArgumentException.class,
        () -> projection.update(1, 0, "PROCEED", true, 5, Instant.now()));
    assertThrows(
        IllegalArgumentException.class, () -> projection.update(1, 2, " ", true, 5, Instant.now()));
    assertThrows(
        NullPointerException.class, () -> projection.update(1, 2, "PROCEED", true, 5, null));
  }

  @Test
  void financialProjectionValidatesTextVersionAndTimestamp() {
    StudentFinancialClearanceProjection projection =
        new StudentFinancialClearanceProjection(
            Mockito.mock(StudentProfile.class),
            Mockito.mock(StudentProgrammeEnrolment.class),
            UUID.randomUUID(),
            true,
            " CLEARED ",
            " Paid ",
            UUID.randomUUID(),
            4,
            Instant.now());
    assertEquals("CLEARED", projection.getClearanceCode());
    assertEquals("Paid", projection.getReason());
    assertThrows(
        IllegalStateException.class,
        () -> projection.update(true, "CLEARED", "Paid", 3, Instant.now()));
    assertThrows(
        IllegalArgumentException.class,
        () -> projection.update(true, null, "Paid", 5, Instant.now()));
    assertThrows(
        IllegalArgumentException.class,
        () -> projection.update(true, "CLEARED", " ", 5, Instant.now()));
    assertThrows(
        NullPointerException.class, () -> projection.update(true, "CLEARED", "Paid", 5, null));
  }
}
