package zw.ac.uz.emhare.studentrecords.registration.governance;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentProfile;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentProgrammeEnrolment;
import zw.ac.uz.emhare.studentrecords.registration.governance.domain.model.RegistrationOverride;
import zw.ac.uz.emhare.studentrecords.registration.governance.domain.model.RegistrationOverrideScopeType;
import zw.ac.uz.emhare.studentrecords.registration.governance.domain.model.RegistrationOverrideStatus;

/**
 * @author Tinashe K
 */
class RegistrationOverrideTest {
  private static final Instant NOW = Instant.parse("2026-08-30T10:00:00Z");

  @Test
  void onlyAnIndependentApproverCanMakeAnOverrideUsable() {
    UUID requester = UUID.randomUUID();
    RegistrationOverride override = registrationOverride(requester, 1);

    assertThrows(
        IllegalStateException.class, () -> override.approve(requester, "Self approval", NOW));
    assertFalse(override.isUsableFor("REGISTRATION_WINDOW", null, NOW));

    override.approve(UUID.randomUUID(), "Exceptional late access approved.", NOW);

    assertTrue(override.isUsableFor("REGISTRATION_WINDOW", null, NOW));
  }

  @Test
  void consumptionIsScopeCheckedAndExhaustsTheApprovedUse() {
    RegistrationOverride override = registrationOverride(UUID.randomUUID(), 1);
    override.approve(UUID.randomUUID(), "Evidence verified.", NOW);

    assertThrows(
        IllegalStateException.class,
        () -> override.consume("PREREQUISITE", null, UUID.randomUUID(), NOW));

    override.consume("REGISTRATION_WINDOW", null, UUID.randomUUID(), NOW);

    assertEquals(RegistrationOverrideStatus.CONSUMED, override.getStatus());
    assertEquals(1, override.getConsumedUses());
    assertFalse(override.isUsableFor("REGISTRATION_WINDOW", null, NOW));
  }

  @Test
  void rejectsInvalidOwnershipTimingUsageTextAndScopeCombinations() {
    StudentProfile student = student();
    StudentProgrammeEnrolment enrolment = enrolment(student);
    StudentProfile differentStudent = student();
    UUID requester = UUID.randomUUID();
    assertThrows(
        IllegalArgumentException.class,
        () ->
            override(
                null,
                enrolment,
                "RULE",
                null,
                RegistrationOverrideScopeType.REGISTRATION,
                null,
                NOW,
                NOW.plusSeconds(1),
                1,
                requester));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            override(
                differentStudent,
                enrolment,
                "RULE",
                null,
                RegistrationOverrideScopeType.REGISTRATION,
                null,
                NOW,
                NOW.plusSeconds(1),
                1,
                requester));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            override(
                student,
                enrolment,
                "RULE",
                null,
                RegistrationOverrideScopeType.REGISTRATION,
                null,
                null,
                NOW.plusSeconds(1),
                1,
                requester));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            override(
                student,
                enrolment,
                "RULE",
                null,
                RegistrationOverrideScopeType.REGISTRATION,
                null,
                NOW,
                NOW,
                1,
                requester));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            override(
                student,
                enrolment,
                "RULE",
                null,
                RegistrationOverrideScopeType.REGISTRATION,
                null,
                NOW,
                NOW.plusSeconds(1),
                0,
                requester));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            override(
                student,
                enrolment,
                " ",
                null,
                RegistrationOverrideScopeType.REGISTRATION,
                null,
                NOW,
                NOW.plusSeconds(1),
                1,
                requester));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            override(
                student,
                enrolment,
                "RULE",
                null,
                null,
                null,
                NOW,
                NOW.plusSeconds(1),
                1,
                requester));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            override(
                student,
                enrolment,
                "RULE",
                null,
                RegistrationOverrideScopeType.REGISTRATION,
                UUID.randomUUID(),
                NOW,
                NOW.plusSeconds(1),
                1,
                requester));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            override(
                student,
                enrolment,
                "RULE",
                null,
                RegistrationOverrideScopeType.RULE,
                null,
                NOW,
                NOW.plusSeconds(1),
                1,
                requester));
    UUID moduleId = UUID.randomUUID();
    assertThrows(
        IllegalArgumentException.class,
        () ->
            override(
                student,
                enrolment,
                "RULE",
                moduleId,
                RegistrationOverrideScopeType.MODULE,
                UUID.randomUUID(),
                NOW,
                NOW.plusSeconds(1),
                1,
                requester));
  }

  @Test
  void supportsModuleAndRuleScopesAcrossValidityAndUsageBoundaries() {
    StudentProfile student = student();
    StudentProgrammeEnrolment enrolment = enrolment(student);
    UUID moduleId = UUID.randomUUID();
    RegistrationOverride moduleOverride =
        override(
            student,
            enrolment,
            " prerequisite ",
            moduleId,
            RegistrationOverrideScopeType.MODULE,
            moduleId,
            NOW.minusSeconds(60),
            NOW.plusSeconds(60),
            2,
            UUID.randomUUID());
    moduleOverride.approve(UUID.randomUUID(), "Evidence approved", NOW.minusSeconds(1));

    assertEquals("PREREQUISITE", moduleOverride.getRuleCode());
    assertFalse(moduleOverride.isUsableFor("PREREQUISITE", moduleId, NOW.minusSeconds(61)));
    assertFalse(moduleOverride.isUsableFor("OTHER", moduleId, NOW));
    assertFalse(moduleOverride.isUsableFor("PREREQUISITE", UUID.randomUUID(), NOW));
    assertTrue(moduleOverride.isUsableFor("prerequisite", moduleId, NOW));
    moduleOverride.consume("PREREQUISITE", moduleId, UUID.randomUUID(), NOW);
    assertEquals(RegistrationOverrideStatus.APPROVED, moduleOverride.getStatus());
    moduleOverride.consume("PREREQUISITE", moduleId, UUID.randomUUID(), NOW.plusSeconds(1));
    assertEquals(RegistrationOverrideStatus.CONSUMED, moduleOverride.getStatus());

    UUID ruleScopeId = UUID.randomUUID();
    RegistrationOverride ruleOverride =
        override(
            student,
            enrolment,
            "PROGRESSION",
            null,
            RegistrationOverrideScopeType.RULE,
            ruleScopeId,
            NOW.minusSeconds(1),
            NOW.plusSeconds(1),
            1,
            UUID.randomUUID());
    ruleOverride.approve(UUID.randomUUID(), "Rule exception approved", NOW);
    assertTrue(ruleOverride.isUsableFor("PROGRESSION", null, NOW));
    assertFalse(ruleOverride.isUsableFor("PROGRESSION", null, NOW.plusSeconds(1)));
  }

  @Test
  void rejectsIndependentlyAndExpiresOnlyApprovedElapsedOverrides() {
    UUID requester = UUID.randomUUID();
    RegistrationOverride rejected = registrationOverride(requester, 1);
    assertThrows(
        IllegalStateException.class, () -> rejected.reject(requester, "Self rejection", NOW));
    UUID decisionMaker = UUID.randomUUID();
    rejected.reject(decisionMaker, "  Evidence was insufficient.  ", NOW);
    assertEquals(RegistrationOverrideStatus.REJECTED, rejected.getStatus());
    assertEquals(decisionMaker, rejected.getDecidedByUserId());
    assertEquals("Evidence was insufficient.", rejected.getDecisionReason());
    assertThrows(
        IllegalStateException.class, () -> rejected.reject(UUID.randomUUID(), "Again", NOW));
    rejected.markExpired(NOW.plusSeconds(7200));
    assertEquals(RegistrationOverrideStatus.REJECTED, rejected.getStatus());

    RegistrationOverride approved = registrationOverride(UUID.randomUUID(), 1);
    approved.approve(UUID.randomUUID(), "Approved", NOW);
    approved.markExpired(NOW.plusSeconds(3599));
    assertEquals(RegistrationOverrideStatus.APPROVED, approved.getStatus());
    approved.markExpired(NOW.plusSeconds(3600));
    assertEquals(RegistrationOverrideStatus.EXPIRED, approved.getStatus());
  }

  @Test
  void normalizesEvidenceAndExposesCompleteAuditState() {
    StudentProfile student = student();
    StudentProgrammeEnrolment enrolment = enrolment(student);
    UUID periodId = UUID.randomUUID();
    UUID requester = UUID.randomUUID();
    RegistrationOverride override =
        new RegistrationOverride(
            student,
            enrolment,
            periodId,
            "WINDOW",
            null,
            RegistrationOverrideScopeType.REGISTRATION,
            null,
            NOW.minusSeconds(10),
            NOW.plusSeconds(10),
            1,
            "  Documented reason.  ",
            " ",
            requester,
            NOW.minusSeconds(20));

    assertEquals(student, override.getStudent());
    assertEquals(enrolment, override.getProgrammeEnrolment());
    assertEquals(periodId, override.getAcademicPeriodId());
    assertEquals("{}", override.getEvidenceJson());
    assertEquals("Documented reason.", override.getRequestReason());
    assertEquals(requester, override.getRequestedByUserId());
    assertNull(override.getLastConsumedAt());
    assertNull(override.getLastConsumedByUserId());
    assertThrows(
        IllegalStateException.class,
        () -> override.consume("WINDOW", null, UUID.randomUUID(), NOW));
  }

  private RegistrationOverride registrationOverride(UUID requester, int maximumUses) {
    StudentProfile student = student();
    StudentProgrammeEnrolment enrolment = enrolment(student);
    return override(
        student,
        enrolment,
        "REGISTRATION_WINDOW",
        null,
        RegistrationOverrideScopeType.REGISTRATION,
        null,
        NOW.minusSeconds(60),
        NOW.plusSeconds(3600),
        maximumUses,
        requester);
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

  private RegistrationOverride override(
      StudentProfile student,
      StudentProgrammeEnrolment enrolment,
      String ruleCode,
      UUID moduleId,
      RegistrationOverrideScopeType scopeType,
      UUID scopeId,
      Instant validFrom,
      Instant validUntil,
      int maximumUses,
      UUID requester) {
    return new RegistrationOverride(
        student,
        enrolment,
        UUID.randomUUID(),
        ruleCode,
        moduleId,
        scopeType,
        scopeId,
        validFrom,
        validUntil,
        maximumUses,
        "Student requires exceptional access.",
        "{}",
        requester,
        NOW.minusSeconds(120));
  }
}
