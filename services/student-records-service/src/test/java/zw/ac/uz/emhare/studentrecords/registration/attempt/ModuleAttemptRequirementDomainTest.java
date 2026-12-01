package zw.ac.uz.emhare.studentrecords.registration.attempt;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentProfile;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentProgrammeEnrolment;
import zw.ac.uz.emhare.studentrecords.registration.attempt.domain.model.ModuleAttemptRequirement;
import zw.ac.uz.emhare.studentrecords.registration.domain.model.RegistrationSession;

/** Module carry/repeat requirement invariants. @author Tinashe K */
class ModuleAttemptRequirementDomainTest {
  @Test
  void constructorRejectsForeignEnrolmentAndIncompleteModuleDetails() {
    StudentProfile student = student();
    StudentProgrammeEnrolment enrolment = enrolment(student);
    assertThrows(
        IllegalArgumentException.class,
        () -> requirement(null, enrolment, "CSC101", "Programming", BigDecimal.TEN));
    assertThrows(
        IllegalArgumentException.class,
        () -> requirement(student, null, "CSC101", "Programming", BigDecimal.TEN));
    assertThrows(
        IllegalArgumentException.class,
        () -> requirement(student, enrolment(student()), "CSC101", "Programming", BigDecimal.TEN));
    assertThrows(
        IllegalArgumentException.class,
        () -> requirement(student, enrolment, null, "Programming", BigDecimal.TEN));
    assertThrows(
        IllegalArgumentException.class,
        () -> requirement(student, enrolment, " ", "Programming", BigDecimal.TEN));
    assertThrows(
        IllegalArgumentException.class,
        () -> requirement(student, enrolment, "CSC101", null, BigDecimal.TEN));
    assertThrows(
        IllegalArgumentException.class,
        () -> requirement(student, enrolment, "CSC101", " ", BigDecimal.TEN));
    assertThrows(
        IllegalArgumentException.class,
        () -> requirement(student, enrolment, "CSC101", "Programming", null));
    assertThrows(
        IllegalArgumentException.class,
        () -> requirement(student, enrolment, "CSC101", "Programming", BigDecimal.ZERO));
  }

  @Test
  void requiredAttemptCanBeFulfilledExactlyOnce() {
    StudentProfile student = student();
    ModuleAttemptRequirement requirement =
        requirement(student, enrolment(student), " CSC101 ", " Programming ", BigDecimal.TEN);
    RegistrationSession registration = mock(RegistrationSession.class);
    requirement.fulfill(registration, Instant.now());
    assertEquals(ModuleAttemptRequirement.Status.FULFILLED, requirement.getStatus());
    assertEquals("CSC101", requirement.getModuleCode());
    assertThrows(
        IllegalStateException.class, () -> requirement.fulfill(registration, Instant.now()));
  }

  private ModuleAttemptRequirement requirement(
      StudentProfile student,
      StudentProgrammeEnrolment enrolment,
      String code,
      String name,
      BigDecimal credits) {
    return new ModuleAttemptRequirement(
        student,
        enrolment,
        UUID.randomUUID(),
        UUID.randomUUID(),
        UUID.randomUUID(),
        code,
        name,
        credits,
        ModuleAttemptRequirement.Type.REPEAT,
        UUID.randomUUID(),
        null,
        1,
        Instant.now());
  }

  private StudentProfile student() {
    StudentProfile student = mock(StudentProfile.class);
    when(student.getId()).thenReturn(UUID.randomUUID());
    return student;
  }

  private StudentProgrammeEnrolment enrolment(StudentProfile student) {
    StudentProgrammeEnrolment enrolment = mock(StudentProgrammeEnrolment.class);
    when(enrolment.getStudent()).thenReturn(student);
    return enrolment;
  }
}
