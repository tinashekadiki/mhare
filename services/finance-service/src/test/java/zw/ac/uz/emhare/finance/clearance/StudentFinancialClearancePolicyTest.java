package zw.ac.uz.emhare.finance.clearance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import zw.ac.uz.emhare.finance.clearance.domain.model.StudentFinancialClearancePolicy;

/** Financial-clearance maker-checker and effectivity rules. @author Tinashe K */
class StudentFinancialClearancePolicyTest {
  private static final Instant NOW = Instant.parse("2026-09-02T08:00:00Z");

  @Test
  void requiresIndependentActivationAndUsesHalfOpenEffectivity() {
    UUID maker = UUID.randomUUID();
    UUID period = UUID.randomUUID();
    var policy =
        new StudentFinancialClearancePolicy(
            " reg-2026 ",
            "Registration threshold",
            period,
            new BigDecimal("25.00"),
            NOW,
            NOW.plusSeconds(3600),
            maker,
            NOW.minusSeconds(10));

    assertThatThrownBy(() -> policy.activate(maker, "Self approval", NOW))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("Another Finance officer");
    policy.activate(UUID.randomUUID(), "Threshold independently verified.", NOW);

    assertThat(policy.getCode()).isEqualTo("REG-2026");
    assertThat(policy.effectiveFor(period, NOW)).isTrue();
    assertThat(policy.effectiveFor(UUID.randomUUID(), NOW)).isFalse();
    assertThat(policy.effectiveFor(period, NOW.plusSeconds(3600))).isFalse();
  }

  @Test
  void rejectsNegativeThresholdAndInvalidDateRange() {
    assertThatThrownBy(
            () ->
                new StudentFinancialClearancePolicy(
                    "POLICY",
                    "Policy",
                    null,
                    new BigDecimal("-0.01"),
                    NOW,
                    null,
                    UUID.randomUUID(),
                    NOW))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("cannot be negative");
    assertThatThrownBy(
            () ->
                new StudentFinancialClearancePolicy(
                    "POLICY", "Policy", null, BigDecimal.ZERO, NOW, NOW, UUID.randomUUID(), NOW))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("after its start");
  }

  @Test
  void constructorAndLifecycleValidateAllEvidenceBeforeChangingState() {
    UUID maker = UUID.randomUUID();
    assertThatThrownBy(() -> policy("POLICY", "Policy", null, maker))
        .isInstanceOf(NullPointerException.class);
    assertThatThrownBy(() -> policy(" ", "Policy", NOW, maker))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> policy("POLICY", null, NOW, maker))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(
            () ->
                new StudentFinancialClearancePolicy(
                    "POLICY", "Policy", null, null, NOW, null, maker, NOW))
        .isInstanceOf(IllegalArgumentException.class);

    StudentFinancialClearancePolicy policy = policy("POLICY", "Policy", NOW, maker);
    assertThatThrownBy(() -> policy.activate(null, "reviewed", NOW))
        .isInstanceOf(IllegalStateException.class);
    assertThatThrownBy(() -> policy.activate(UUID.randomUUID(), " ", NOW))
        .isInstanceOf(IllegalArgumentException.class);
    assertThat(policy.getStatus()).isEqualTo(StudentFinancialClearancePolicy.Status.DRAFT);
    assertThatThrownBy(() -> policy.activate(UUID.randomUUID(), "reviewed", null))
        .isInstanceOf(NullPointerException.class);
    assertThat(policy.getStatus()).isEqualTo(StudentFinancialClearancePolicy.Status.DRAFT);

    policy.activate(UUID.randomUUID(), "reviewed", NOW);
    assertThatThrownBy(() -> policy.activate(UUID.randomUUID(), "again", NOW))
        .isInstanceOf(IllegalStateException.class);
    assertThatThrownBy(() -> policy.retire(null, "retire", NOW))
        .isInstanceOf(NullPointerException.class);
    assertThatThrownBy(() -> policy.retire(UUID.randomUUID(), " ", NOW))
        .isInstanceOf(IllegalArgumentException.class);
    assertThat(policy.getStatus()).isEqualTo(StudentFinancialClearancePolicy.Status.ACTIVE);
    policy.retire(UUID.randomUUID(), "superseded", NOW);
    assertThatThrownBy(() -> policy.retire(UUID.randomUUID(), "again", NOW))
        .isInstanceOf(IllegalStateException.class);
  }

  @Test
  void globalOpenEndedPolicyUsesHalfOpenStartBoundary() {
    StudentFinancialClearancePolicy policy =
        new StudentFinancialClearancePolicy(
            "GLOBAL",
            "Global",
            null,
            BigDecimal.ZERO,
            NOW,
            null,
            UUID.randomUUID(),
            NOW.minusSeconds(1));
    policy.activate(UUID.randomUUID(), "reviewed", NOW);
    assertThat(policy.effectiveFor(UUID.randomUUID(), NOW.minusNanos(1))).isFalse();
    assertThat(policy.effectiveFor(UUID.randomUUID(), NOW)).isTrue();
    assertThat(policy.effectiveFor(UUID.randomUUID(), NOW.plusSeconds(10))).isTrue();
  }

  private StudentFinancialClearancePolicy policy(
      String code, String name, Instant validFrom, UUID maker) {
    return new StudentFinancialClearancePolicy(
        code, name, null, BigDecimal.ZERO, validFrom, null, maker, NOW);
  }
}
