package zw.ac.uz.emhare.studentrecords.registration.amendment;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import zw.ac.uz.emhare.studentrecords.registration.amendment.domain.model.RegistrationAmendment;
import zw.ac.uz.emhare.studentrecords.registration.domain.model.*;

/**
 * @author Tinashe K
 */
class RegistrationAmendmentTest {
  @Test
  void normalWindowAmendmentAppliesWithoutInventingASecondApproval() {
    RegistrationSession registration = mock(RegistrationSession.class);
    when(registration.getStatus()).thenReturn(RegistrationStatus.CONFIRMED);
    UUID requester = UUID.randomUUID();
    RegistrationAmendment amendment =
        new RegistrationAmendment(
            registration,
            1,
            "Replace the selected elective Module.",
            "[]",
            "[]",
            null,
            null,
            false,
            requester,
            Instant.parse("2026-09-02T00:00:00Z"));
    amendment.applyAutomatically(requester, Instant.parse("2026-09-02T00:01:00Z"));
    assertEquals(RegistrationAmendment.Status.APPLIED, amendment.getStatus());
    assertNull(amendment.getDecidedByUserId());
    assertEquals(requester, amendment.getAppliedByUserId());
  }

  @Test
  void closedWindowAmendmentRequiresIndependentDecision() {
    RegistrationSession registration = mock(RegistrationSession.class);
    when(registration.getStatus()).thenReturn(RegistrationStatus.CONFIRMED);
    UUID requester = UUID.randomUUID();
    RegistrationAmendment amendment =
        new RegistrationAmendment(
            registration,
            1,
            "Correct the registered elective Module.",
            "[]",
            "[]",
            null,
            null,
            true,
            requester,
            Instant.now());
    assertThrows(
        IllegalStateException.class, () -> amendment.applyAutomatically(requester, Instant.now()));
    assertThrows(
        IllegalStateException.class,
        () -> amendment.decide(true, requester, "Self approval", Instant.now()));
    UUID checker = UUID.randomUUID();
    amendment.decide(true, checker, "Evidence checked and approved.", Instant.now());
    assertEquals(RegistrationAmendment.Status.APPLIED, amendment.getStatus());
    assertEquals(checker, amendment.getDecidedByUserId());
  }
}
