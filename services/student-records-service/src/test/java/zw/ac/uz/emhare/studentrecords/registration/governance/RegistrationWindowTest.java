package zw.ac.uz.emhare.studentrecords.registration.governance;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentType;
import zw.ac.uz.emhare.studentrecords.registration.governance.domain.model.RegistrationWindow;
import zw.ac.uz.emhare.studentrecords.registration.governance.domain.model.RegistrationWindowContext;
import zw.ac.uz.emhare.studentrecords.registration.governance.domain.model.RegistrationWindowStatus;
import zw.ac.uz.emhare.studentrecords.registration.governance.domain.model.RegistrationWindowType;

/**
 * @author Tinashe K
 */
class RegistrationWindowTest {
  private static final Instant OPENS = Instant.parse("2026-08-01T00:00:00Z");
  private static final Instant CLOSES = Instant.parse("2026-09-01T00:00:00Z");

  @Test
  void requiresIndependentApprovalAndRetainsScopeSpecificity() {
    UUID requester = UUID.randomUUID();
    UUID programmeId = UUID.randomUUID();
    RegistrationWindow window =
        window(requester, null, null, programmeId, StudentType.REGULAR, 2, 3, 6, "36", "72");

    assertThrows(
        IllegalStateException.class,
        () -> window.activate(requester, "Self approval", OPENS.minusSeconds(1)));

    UUID approver = UUID.randomUUID();
    window.activate(approver, "Registry policy reviewed.", OPENS.minusSeconds(1));

    assertEquals(RegistrationWindowStatus.ACTIVE, window.getStatus());
    assertEquals(3, window.specificity());
    assertTrue(
        window.appliesTo(
            new RegistrationWindowContext(
                window.getAcademicPeriodId(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                programmeId,
                StudentType.REGULAR,
                2)));
  }

  @Test
  void enforcesConfiguredModuleAndCreditLimits() {
    RegistrationWindow window =
        window(UUID.randomUUID(), null, null, null, null, null, 3, 6, "36", "72");

    assertThrows(IllegalStateException.class, () -> window.validateLimits(2, new BigDecimal("48")));
    assertThrows(IllegalStateException.class, () -> window.validateLimits(4, new BigDecimal("80")));
    window.validateLimits(4, new BigDecimal("48"));
  }

  @Test
  void rejectsInvalidIdentityTimingStageAndLimitConfigurations() {
    UUID requester = UUID.randomUUID();
    assertThrows(
        IllegalArgumentException.class,
        () ->
            new RegistrationWindow(
                " ",
                "Name",
                UUID.randomUUID(),
                RegistrationWindowType.NORMAL,
                OPENS,
                CLOSES,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                requester,
                OPENS));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            new RegistrationWindow(
                "CODE",
                " ",
                UUID.randomUUID(),
                RegistrationWindowType.NORMAL,
                OPENS,
                CLOSES,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                requester,
                OPENS));
    assertThrows(
        IllegalArgumentException.class,
        () -> invalidWindow(requester, null, OPENS, null, null, null, null, null));
    assertThrows(
        IllegalArgumentException.class,
        () -> invalidWindow(requester, OPENS, OPENS, null, null, null, null, null));
    assertThrows(
        IllegalArgumentException.class,
        () -> invalidWindow(requester, OPENS, CLOSES, 0, null, null, null, null));
    assertThrows(
        IllegalArgumentException.class,
        () -> invalidWindow(requester, OPENS, CLOSES, null, -1, null, null, null));
    assertThrows(
        IllegalArgumentException.class,
        () -> invalidWindow(requester, OPENS, CLOSES, null, 3, 2, null, null));
    assertThrows(
        IllegalArgumentException.class,
        () -> invalidWindow(requester, OPENS, CLOSES, null, null, 0, null, null));
    assertThrows(
        IllegalArgumentException.class,
        () -> invalidWindow(requester, OPENS, CLOSES, null, null, null, "-1", null));
    assertThrows(
        IllegalArgumentException.class,
        () -> invalidWindow(requester, OPENS, CLOSES, null, null, null, null, "0"));
    assertThrows(
        IllegalArgumentException.class,
        () -> invalidWindow(requester, OPENS, CLOSES, null, null, null, "10", "5"));
  }

  @Test
  void matchesEveryOptionalScopeDimensionAndOpeningBoundary() {
    UUID levelId = UUID.randomUUID();
    UUID unitId = UUID.randomUUID();
    UUID programmeId = UUID.randomUUID();
    RegistrationWindow window =
        window(
            UUID.randomUUID(),
            levelId,
            unitId,
            programmeId,
            StudentType.REGULAR,
            2,
            null,
            null,
            null,
            null);
    UUID periodId = window.getAcademicPeriodId();
    RegistrationWindowContext matching =
        new RegistrationWindowContext(
            periodId, levelId, unitId, programmeId, StudentType.REGULAR, 2);
    assertTrue(window.appliesTo(matching));
    assertFalse(
        window.appliesTo(
            new RegistrationWindowContext(
                UUID.randomUUID(), levelId, unitId, programmeId, StudentType.REGULAR, 2)));
    assertFalse(
        window.appliesTo(
            new RegistrationWindowContext(
                periodId, UUID.randomUUID(), unitId, programmeId, StudentType.REGULAR, 2)));
    assertFalse(
        window.appliesTo(
            new RegistrationWindowContext(
                periodId, levelId, UUID.randomUUID(), programmeId, StudentType.REGULAR, 2)));
    assertFalse(
        window.appliesTo(
            new RegistrationWindowContext(
                periodId, levelId, unitId, UUID.randomUUID(), StudentType.REGULAR, 2)));
    assertFalse(
        window.appliesTo(
            new RegistrationWindowContext(
                periodId, levelId, unitId, programmeId, StudentType.PART_TIME, 2)));
    assertFalse(
        window.appliesTo(
            new RegistrationWindowContext(
                periodId, levelId, unitId, programmeId, StudentType.REGULAR, 3)));
    assertEquals(5, window.specificity());
    assertFalse(window.isOpenAt(OPENS));
    window.activate(UUID.randomUUID(), "Policy independently approved", OPENS.minusSeconds(1));
    assertFalse(window.isOpenAt(OPENS.minusNanos(1)));
    assertTrue(window.isOpenAt(OPENS));
    assertFalse(window.isOpenAt(CLOSES));
  }

  @Test
  void retiresOnlyAnActiveWindowAndPreservesGovernanceEvidence() {
    RegistrationWindow window =
        window(UUID.randomUUID(), null, null, null, null, null, null, null, null, null);
    assertThrows(
        IllegalStateException.class, () -> window.retire(UUID.randomUUID(), "Too early", OPENS));
    UUID approver = UUID.randomUUID();
    window.activate(approver, "Approved", OPENS.minusSeconds(1));
    assertThrows(
        IllegalStateException.class,
        () -> window.activate(UUID.randomUUID(), "Already active", OPENS));
    UUID retiree = UUID.randomUUID();
    window.retire(retiree, "  Superseded by the next window.  ", OPENS.plusSeconds(30));

    assertEquals(RegistrationWindowStatus.RETIRED, window.getStatus());
    assertEquals(retiree, window.getRetiredByUserId());
    assertEquals(OPENS.plusSeconds(30), window.getRetiredAt());
    assertEquals("Superseded by the next window.", window.getRetirementReason());
    assertFalse(window.isOpenAt(OPENS.plusSeconds(60)));
    assertThrows(
        IllegalStateException.class,
        () -> window.retire(UUID.randomUUID(), "Again", OPENS.plusSeconds(60)));
  }

  @Test
  void normalizesCodeAndDefaultRuleConfigurationAndCoversRemainingLimitBoundaries() {
    RegistrationWindow defaultConfiguration =
        new RegistrationWindow(
            "  late-window  ",
            "  Late window  ",
            UUID.randomUUID(),
            RegistrationWindowType.LATE,
            OPENS,
            CLOSES,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            " ",
            UUID.randomUUID(),
            OPENS.minusSeconds(1));
    assertEquals("LATE-WINDOW", defaultConfiguration.getCode());
    assertEquals("Late window", defaultConfiguration.getName());
    assertEquals("{}", defaultConfiguration.getRuleConfigurationJson());
    assertNull(defaultConfiguration.getApprovedByUserId());

    RegistrationWindow limits =
        window(UUID.randomUUID(), null, null, null, null, null, 2, 4, "24", "48");
    assertThrows(IllegalStateException.class, () -> limits.validateLimits(5, new BigDecimal("36")));
    assertThrows(IllegalStateException.class, () -> limits.validateLimits(3, new BigDecimal("12")));
  }

  private static RegistrationWindow invalidWindow(
      UUID requester,
      Instant opens,
      Instant closes,
      Integer stage,
      Integer minimumModules,
      Integer maximumModules,
      String minimumCredits,
      String maximumCredits) {
    return new RegistrationWindow(
        "CODE",
        "Name",
        UUID.randomUUID(),
        RegistrationWindowType.NORMAL,
        opens,
        closes,
        null,
        null,
        null,
        null,
        stage,
        minimumModules,
        maximumModules,
        minimumCredits == null ? null : new BigDecimal(minimumCredits),
        maximumCredits == null ? null : new BigDecimal(maximumCredits),
        null,
        requester,
        OPENS.minusSeconds(1));
  }

  static RegistrationWindow window(
      UUID requester,
      UUID programmeLevelId,
      UUID academicUnitId,
      UUID programmeId,
      StudentType studentType,
      Integer stage,
      Integer minimumModules,
      Integer maximumModules,
      String minimumCredits,
      String maximumCredits) {
    return new RegistrationWindow(
        "2026-NORMAL-" + UUID.randomUUID(),
        "2026 normal registration",
        UUID.randomUUID(),
        RegistrationWindowType.NORMAL,
        OPENS,
        CLOSES,
        programmeLevelId,
        academicUnitId,
        programmeId,
        studentType,
        stage,
        minimumModules,
        maximumModules,
        minimumCredits == null ? null : new BigDecimal(minimumCredits),
        maximumCredits == null ? null : new BigDecimal(maximumCredits),
        "{}",
        requester,
        OPENS.minusSeconds(3600));
  }
}
