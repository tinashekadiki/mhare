package zw.ac.uz.emhare.admissions.application;

import static org.assertj.core.api.Assertions.*;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import zw.ac.uz.emhare.admissions.domain.model.*;

/**
 * Correction decisions keep the original stage and require independent authority. @author Tinashe K
 */
class AdmissionDecisionCorrectionTest {
  @Test
  void twoStaffMembersMustAgreeBeforeChangingAnAdmissionsOutcome() {
    UUID maker = UUID.randomUUID(), checker = UUID.randomUUID();
    var request =
        new AdmissionDecisionCorrection(
            UUID.randomUUID(),
            UUID.randomUUID(),
            ApplicationStatus.OFFERED,
            3,
            "Letter issued against the incorrect recommendation.",
            maker,
            Instant.now());
    assertThatThrownBy(
            () -> request.decide(true, "Checked the signed minutes", maker, Instant.now(), false))
        .isInstanceOf(IllegalStateException.class);
    request.decide(true, "Checked the signed minutes", checker, Instant.now(), false);
    assertThat(request.state()).isEqualTo("APPLIED");
    assertThat(request.originalStatus()).isEqualTo(ApplicationStatus.OFFERED);
    assertThat(request.decidedBy()).isEqualTo(checker);
    assertThatThrownBy(
            () -> request.decide(false, "Updated decision", checker, Instant.now(), false))
        .isInstanceOf(IllegalStateException.class);
  }

  @Test
  void aHandedOffDecisionStaysPendingRegistryAndRejectedRequestsNeverReopenCases() {
    UUID maker = UUID.randomUUID(), checker = UUID.randomUUID();
    var accepted =
        new AdmissionDecisionCorrection(
            UUID.randomUUID(),
            UUID.randomUUID(),
            ApplicationStatus.CONVERTED,
            3,
            "Acceptance entered against the wrong record",
            maker,
            Instant.now());
    accepted.decide(true, "Confirmed against the original", checker, Instant.now(), true);
    assertThat(accepted.state()).isEqualTo("AWAITING_REGISTRY");
    var rejected =
        new AdmissionDecisionCorrection(
            UUID.randomUUID(),
            UUID.randomUUID(),
            ApplicationStatus.UNDER_REVIEW,
            2,
            "Confirmation recorded before verification",
            maker,
            Instant.now());
    rejected.decide(false, "Original verification is valid", checker, Instant.now(), false);
    assertThat(rejected.state()).isEqualTo("REJECTED");
  }
}
