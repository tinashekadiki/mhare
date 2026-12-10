package zw.ac.uz.emhare.admissions.application;

import static org.assertj.core.api.Assertions.*;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import zw.ac.uz.emhare.admissions.domain.model.*;

/**
 * @author Tinashe K
 */
class IntakeMovementTest {
  @Test
  void movedApplicationsRetainOnlyEligibleAdmissionsStages() {
    for (var state :
        java.util.List.of(
            ApplicationStatus.SUBMITTED,
            ApplicationStatus.ACCEPTED,
            ApplicationStatus.UNDER_ACADEMIC_REVIEW,
            ApplicationStatus.DRAFT)) assertThat(ApplicationIntakeMovement.permits(state)).isTrue();
    for (var state :
        java.util.List.of(
            ApplicationStatus.CONVERTED,
            ApplicationStatus.WITHDRAWN,
            ApplicationStatus.REJECTED,
            ApplicationStatus.OFFERED))
      assertThat(ApplicationIntakeMovement.permits(state)).isFalse();
  }

  @Test
  void aRepeatedRequestMustMatchTheOriginTheOperatorAndTheDestination() {
    var actor = UUID.randomUUID();
    var origin = UUID.randomUUID();
    var destination = UUID.randomUUID();
    var record =
        new ApplicationIntakeMovement(
            UUID.randomUUID(),
            UUID.randomUUID(),
            origin,
            destination,
            ApplicationStatus.ACCEPTED,
            9,
            actor,
            "Approved move to the next intake",
            java.time.Instant.now(),
            "FEE_FREE",
            null);
    assertThat(record.matches(origin, destination, actor, "Approved move to the next intake"))
        .isTrue();
    assertThat(record.matches(origin, UUID.randomUUID(), actor, "Approved move to the next intake"))
        .isFalse();
    assertThat(
            record.matches(
                origin, destination, UUID.randomUUID(), "Approved move to the next intake"))
        .isFalse();
    assertThat(record.matches(origin, destination, actor, "Different request")).isFalse();
  }
}
