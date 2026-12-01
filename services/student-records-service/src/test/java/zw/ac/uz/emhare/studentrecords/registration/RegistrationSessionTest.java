package zw.ac.uz.emhare.studentrecords.registration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import zw.ac.uz.emhare.common.messaging.AcceptedOfferReadyForConversionEvent;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentProfile;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentProgrammeEnrolment;
import zw.ac.uz.emhare.studentrecords.registration.AcademicRegistrationCatalogueClient.RegistrationCatalogue;
import zw.ac.uz.emhare.studentrecords.registration.AcademicRegistrationCatalogueClient.RegistrationModuleOption;
import zw.ac.uz.emhare.studentrecords.registration.domain.model.RegistrationSession;
import zw.ac.uz.emhare.studentrecords.registration.domain.model.RegistrationStatus;
import zw.ac.uz.emhare.studentrecords.registration.domain.model.RegistrationType;
import zw.ac.uz.emhare.studentrecords.registration.governance.domain.model.RegistrationOverride;
import zw.ac.uz.emhare.studentrecords.registration.governance.domain.model.RegistrationWindow;
import zw.ac.uz.emhare.studentrecords.registration.governance.domain.model.RegistrationWindowType;

/**
 * @author Tinashe K
 */
class RegistrationSessionTest {

  private static final Instant INITIATED_AT = Instant.parse("2027-07-01T08:00:00Z");
  private static final UUID ACTOR = UUID.fromString("98f755af-cbd9-4dbf-9ac8-df1abc6c4e38");

  @Test
  void completesDraftWithoutManualApprovalStages() {
    RegistrationSession registration = registration();

    assertEquals(RegistrationStatus.DRAFT, registration.getStatus());
    registration.complete(
        ACTOR,
        "Student completed every required registration step.",
        INITIATED_AT.plusSeconds(60),
        0);

    assertEquals(RegistrationStatus.CONFIRMED, registration.getStatus());
    assertNotNull(registration.getSubmittedAt());
    assertEquals(null, registration.getAcademicApprovedAt());
    assertNotNull(registration.getConfirmedAt());
  }

  @Test
  void rejectsBlankCompletionReasons() {
    RegistrationSession registration = registration();

    assertThrows(
        IllegalArgumentException.class,
        () -> registration.complete(ACTOR, "  ", INITIATED_AT.plusSeconds(60), 0));
  }

  @Test
  void completionRequiresCurrentVersionActorAndTimestampAndPreservesSubmissionEvidence() {
    RegistrationSession registration = registration();
    assertThrows(
        IllegalStateException.class,
        () -> registration.complete(ACTOR, "Complete", INITIATED_AT.plusSeconds(1), 1));
    assertThrows(
        IllegalArgumentException.class,
        () -> registration.complete(null, "Complete", INITIATED_AT.plusSeconds(1), 0));
    assertThrows(
        IllegalArgumentException.class, () -> registration.complete(ACTOR, "Complete", null, 0));
    Instant submittedAt = INITIATED_AT.plusSeconds(10);
    ReflectionTestUtils.setField(registration, "submittedAt", submittedAt);

    registration.complete(ACTOR, "  Automatically validated.  ", INITIATED_AT.plusSeconds(20), 0);

    assertEquals(submittedAt, registration.getSubmittedAt());
    assertEquals("Automatically validated.", registration.getStatusReason());
    assertEquals(ACTOR, registration.getConfirmedByUserId());
    assertTrue(registration.isAutomaticallyConfirmed());
  }

  @Test
  void recordsExactlyOneRegistrationPolicyAndSwitchesBetweenWindowAndOverrideEvidence() {
    RegistrationSession registration = registration();
    RegistrationWindow window = mock(RegistrationWindow.class);
    UUID windowId = UUID.randomUUID();
    when(window.getId()).thenReturn(windowId);
    when(window.getCode()).thenReturn("2027-NORMAL");
    when(window.getWindowType()).thenReturn(RegistrationWindowType.NORMAL);
    when(window.getOpensAt()).thenReturn(INITIATED_AT.minusSeconds(60));
    when(window.getClosesAt()).thenReturn(INITIATED_AT.plusSeconds(3600));
    RegistrationOverride override = mock(RegistrationOverride.class);
    UUID overrideId = UUID.randomUUID();
    when(override.getId()).thenReturn(overrideId);

    assertThrows(
        IllegalArgumentException.class,
        () -> registration.recordRegistrationPolicy(null, null, false, null));
    assertThrows(
        IllegalArgumentException.class,
        () -> registration.recordRegistrationPolicy(window, override, false, null));
    registration.recordRegistrationPolicy(window, null, false, INITIATED_AT);
    assertEquals(windowId, registration.getRegistrationWindowId());
    assertEquals("2027-NORMAL", registration.getRegistrationWindowCode());
    assertEquals("NORMAL", registration.getRegistrationWindowType());
    assertNull(registration.getWindowOverrideId());
    assertFalse(registration.isLateRegistration());

    registration.recordRegistrationPolicy(null, override, true, INITIATED_AT.plusSeconds(1));
    assertNull(registration.getRegistrationWindowId());
    assertNull(registration.getRegistrationWindowCode());
    assertNull(registration.getRegistrationWindowType());
    assertNull(registration.getRegistrationWindowOpensAt());
    assertNull(registration.getRegistrationWindowClosesAt());
    assertEquals(overrideId, registration.getWindowOverrideId());
    assertTrue(registration.isLateRegistration());
    assertEquals(INITIATED_AT.plusSeconds(1), registration.getCompletionPolicyCheckedAt());
  }

  @Test
  void validatesEligibilityEvidenceAndFinancialClearanceRefreshState() {
    RegistrationSession registration = registration();
    assertThrows(
        IllegalArgumentException.class,
        () -> registration.recordEligibilityEvidence(null, INITIATED_AT));
    assertThrows(
        IllegalArgumentException.class,
        () -> registration.recordEligibilityEvidence(" ", INITIATED_AT));
    assertThrows(
        IllegalArgumentException.class, () -> registration.recordEligibilityEvidence("{}", null));
    registration.recordEligibilityEvidence("  {\"eligible\":true}  ", INITIATED_AT);
    assertEquals("{\"eligible\":true}", registration.getEligibilityEvidenceJson());
    assertEquals(INITIATED_AT, registration.getEligibilityCheckedAt());

    assertEquals(1, registration.requestFinancialClearance(INITIATED_AT.plusSeconds(1)));
    assertEquals(2, registration.requestFinancialClearance(INITIATED_AT.plusSeconds(2)));
    assertEquals(INITIATED_AT.plusSeconds(2), registration.getFinancialClearanceRequestedAt());
    int sequence = registration.getFinancialClearanceRequestSequence();
    assertThrows(NullPointerException.class, () -> registration.requestFinancialClearance(null));
    assertEquals(sequence, registration.getFinancialClearanceRequestSequence());
  }

  @Test
  void financialClearanceCannotRefreshTerminalRegistrations() {
    for (RegistrationStatus status :
        List.of(
            RegistrationStatus.CONFIRMED,
            RegistrationStatus.REJECTED,
            RegistrationStatus.CANCELLED)) {
      RegistrationSession registration = registration();
      ReflectionTestUtils.setField(registration, "status", status);
      assertThrows(
          IllegalStateException.class, () -> registration.requestFinancialClearance(INITIATED_AT));
    }
  }

  @Test
  void rejectsOnlyPendingRegistrationsWithCompleteAuditEvidence() {
    for (RegistrationStatus status :
        List.of(RegistrationStatus.SUBMITTED, RegistrationStatus.ACADEMIC_APPROVED)) {
      RegistrationSession registration = registration();
      ReflectionTestUtils.setField(registration, "status", status);
      RegistrationStatus previous =
          registration.reject(ACTOR, "  Eligibility evidence failed.  ", INITIATED_AT, 0);
      assertEquals(status, previous);
      assertEquals(RegistrationStatus.REJECTED, registration.getStatus());
      assertEquals("Eligibility evidence failed.", registration.getStatusReason());
      assertEquals(ACTOR, ReflectionTestUtils.getField(registration, "rejectedByUserId"));
      assertEquals(INITIATED_AT, ReflectionTestUtils.getField(registration, "rejectedAt"));
    }

    for (RegistrationStatus status :
        List.of(
            RegistrationStatus.DRAFT,
            RegistrationStatus.CONFIRMED,
            RegistrationStatus.REJECTED,
            RegistrationStatus.CANCELLED)) {
      RegistrationSession registration = registration();
      ReflectionTestUtils.setField(registration, "status", status);
      assertThrows(
          IllegalStateException.class,
          () -> registration.reject(ACTOR, "Rejected", INITIATED_AT, 0));
    }
  }

  @Test
  void rejectionValidationIsAtomicAndRequiresActorTimestampReasonAndVersion() {
    RegistrationSession registration = registration();
    ReflectionTestUtils.setField(registration, "status", RegistrationStatus.SUBMITTED);
    assertThrows(
        IllegalArgumentException.class, () -> registration.reject(ACTOR, " ", INITIATED_AT, 0));
    assertEquals(RegistrationStatus.SUBMITTED, registration.getStatus());
    assertThrows(
        IllegalArgumentException.class,
        () -> registration.reject(null, "Rejected", INITIATED_AT, 0));
    assertThrows(
        IllegalArgumentException.class, () -> registration.reject(ACTOR, "Rejected", null, 0));
    assertThrows(
        IllegalStateException.class, () -> registration.reject(ACTOR, "Rejected", INITIATED_AT, 1));
    assertEquals(RegistrationStatus.SUBMITTED, registration.getStatus());
  }

  private RegistrationSession registration() {
    AcceptedOfferReadyForConversionEvent event =
        new AcceptedOfferReadyForConversionEvent(
            UUID.randomUUID(),
            AcceptedOfferReadyForConversionEvent.CURRENT_SCHEMA_VERSION,
            INITIATED_AT,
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
            LocalDate.of(2027, 8, 16));
    StudentProfile student = new StudentProfile("STU-2027-0000001", event);
    StudentProgrammeEnrolment enrolment = new StudentProgrammeEnrolment(student, event);
    RegistrationCatalogue catalogue =
        new RegistrationCatalogue(
            UUID.randomUUID(),
            "2027-S1",
            "Semester 1",
            LocalDate.of(2027, 8, 16),
            LocalDate.of(2027, 12, 15),
            event.programmeVersionId(),
            event.programmeId(),
            event.programmeCode(),
            event.programmeName(),
            "2027",
            UUID.randomUUID(),
            "BUS",
            "Business School",
            UUID.randomUUID(),
            "UG",
            "Undergraduate",
            1,
            List.of(
                new RegistrationModuleOption(
                    UUID.randomUUID(),
                    UUID.randomUUID(),
                    "ACC101",
                    "Financial Accounting I",
                    "COMPULSORY",
                    new BigDecimal("12.00"),
                    new BigDecimal("50.00"),
                    1)));
    return new RegistrationSession(
        "REG-00000001", student, enrolment, catalogue, RegistrationType.NORMAL, INITIATED_AT);
  }
}
