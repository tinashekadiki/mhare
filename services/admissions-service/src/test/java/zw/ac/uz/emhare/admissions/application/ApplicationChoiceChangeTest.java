package zw.ac.uz.emhare.admissions.application;

import static org.assertj.core.api.Assertions.*;

import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import zw.ac.uz.emhare.admissions.domain.model.*;
import zw.ac.uz.emhare.admissions.domain.model.ProgrammeChoiceSelection;

class ApplicationChoiceChangeTest {
  final Instant from = Instant.parse("2027-02-01T00:00:00Z"), until = from.plusSeconds(86400);

  @Test
  void intakeWindowIncludesItsOpeningAndClosesAtTheConfiguredInstant() {
    var window = new IntakeChoiceChangeWindow(UUID.randomUUID());
    assertThat(window.openAt(from)).isFalse();
    window.configure(from, until, "Approved January review window");
    assertThat(window.openAt(from.minusNanos(1))).isFalse();
    assertThat(window.openAt(from)).isTrue();
    assertThat(window.openAt(until.minusNanos(1))).isTrue();
    assertThat(window.openAt(until)).isFalse();
    assertThatThrownBy(() -> window.configure(until, from, "Invalid period"))
        .isInstanceOf(IllegalArgumentException.class);
    window.configure(null, null, "Closed by Admissions");
    assertThat(window.openAt(from)).isFalse();
  }

  @Test
  void preservesBothRankingsAndOnlyTheFirstDecision() {
    UUID first = UUID.randomUUID(), second = UUID.randomUUID(), actor = UUID.randomUUID();
    var before = List.of(new ProgrammeChoiceSelection(first, List.of()));
    var after = List.of(new ProgrammeChoiceSelection(second, List.of()));
    var row =
        new ApplicationChoiceChange(
            UUID.randomUUID(),
            UUID.randomUUID(),
            before,
            after,
            "I prefer the revised programme",
            actor,
            from);
    assertThat(row.original()).isEqualTo(before);
    assertThat(row.requested()).isEqualTo(after);
    row.decide(true, "Programme and choices checked", UUID.randomUUID(), until);
    assertThat(row.outcome()).isEqualTo("APPROVED");
    assertThatThrownBy(() -> row.decide(false, "Changed my mind about the request", actor, until))
        .isInstanceOf(IllegalStateException.class);
    assertThatThrownBy(
            () ->
                new ApplicationChoiceChange(
                    UUID.randomUUID(),
                    UUID.randomUUID(),
                    before,
                    before,
                    "No change in ranking",
                    actor,
                    from))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
