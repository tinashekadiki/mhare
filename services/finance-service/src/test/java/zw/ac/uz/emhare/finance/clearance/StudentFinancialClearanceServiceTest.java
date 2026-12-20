package zw.ac.uz.emhare.finance.clearance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import zw.ac.uz.emhare.common.messaging.StudentFinancialClearanceRequestedEvent;
import zw.ac.uz.emhare.finance.clearance.domain.model.StudentFinancialClearanceEvaluation;
import zw.ac.uz.emhare.finance.clearance.domain.model.StudentFinancialClearancePolicy;
import zw.ac.uz.emhare.finance.clearance.infrastructure.persistence.StudentFinancialClearanceEvaluationRepository;
import zw.ac.uz.emhare.finance.clearance.infrastructure.persistence.StudentFinancialClearancePolicyRepository;
import zw.ac.uz.emhare.finance.collections.infrastructure.persistence.StudentAccountRegister;
import zw.ac.uz.emhare.finance.integration.FinanceIntegrationOutboxService;
import zw.ac.uz.emhare.finance.student.domain.model.StudentFinanceAccount;
import zw.ac.uz.emhare.finance.student.infrastructure.persistence.StudentFinanceAccountRepository;

/** Finance-owned balance and policy evaluation. @author Tinashe K */
@ExtendWith(MockitoExtension.class)
class StudentFinancialClearanceServiceTest {
  private static final Instant NOW = Instant.parse("2026-09-02T08:00:00Z");
  @Mock private StudentFinancialClearancePolicyRepository policies;
  @Mock private StudentFinancialClearanceEvaluationRepository evaluations;
  @Mock private StudentFinanceAccountRepository accounts;
  @Mock private StudentAccountRegister collections;
  @Mock private FinanceIntegrationOutboxService outbox;
  @Mock private StudentFinanceAccount account;
  private StudentFinancialClearanceService service;

  @BeforeEach
  void setUp() {
    service =
        new StudentFinancialClearanceService(
            policies, evaluations, accounts, collections, outbox, Clock.fixed(NOW, ZoneOffset.UTC));
  }

  @Test
  void periodPolicyOverridesGlobalPolicyAndUsesTheLiveUsdBalance() {
    StudentFinancialClearanceRequestedEvent request = request();
    UUID accountId = UUID.randomUUID();
    StudentFinancialClearancePolicy global = activePolicy(null, new BigDecimal("0.00"));
    StudentFinancialClearancePolicy period =
        activePolicy(request.academicPeriodId(), new BigDecimal("25.00"));
    when(evaluations.findByRequestEventIdAndDeletedAtIsNull(request.eventId()))
        .thenReturn(Optional.empty());
    when(accounts.findByStudentIdAndDeletedAtIsNull(request.studentId()))
        .thenReturn(Optional.of(account));
    when(account.getId()).thenReturn(accountId);
    when(collections.baseBalance(accountId)).thenReturn(new BigDecimal("20.00"));
    when(policies.findAllByStatusAndDeletedAtIsNull(StudentFinancialClearancePolicy.Status.ACTIVE))
        .thenReturn(List.of(global, period));
    retainSavedEvaluation();

    StudentFinancialClearanceEvaluation result = service.evaluate(request);

    assertThat(result.isCleared()).isTrue();
    assertThat(result.getPolicy()).isSameAs(period);
    assertThat(result.getOutstandingBaseAmount()).isEqualByComparingTo("20.00");
    assertThat(result.getBaseCurrencyCode()).isEqualTo("USD");
    verify(outbox).enqueueFinancialClearanceEvaluated(result);
  }

  @Test
  void missingPolicyFailsClosedWithDurableEvidence() {
    StudentFinancialClearanceRequestedEvent request = request();
    when(evaluations.findByRequestEventIdAndDeletedAtIsNull(request.eventId()))
        .thenReturn(Optional.empty());
    when(accounts.findByStudentIdAndDeletedAtIsNull(request.studentId()))
        .thenReturn(Optional.of(account));
    when(account.getId()).thenReturn(UUID.randomUUID());
    when(collections.baseBalance(any())).thenReturn(BigDecimal.ZERO);
    when(policies.findAllByStatusAndDeletedAtIsNull(StudentFinancialClearancePolicy.Status.ACTIVE))
        .thenReturn(List.of());
    retainSavedEvaluation();

    service.evaluate(request);

    ArgumentCaptor<StudentFinancialClearanceEvaluation> saved =
        ArgumentCaptor.forClass(StudentFinancialClearanceEvaluation.class);
    verify(evaluations).saveAndFlush(saved.capture());
    assertThat(saved.getValue().isCleared()).isFalse();
    assertThat(saved.getValue().getClearanceCode()).isEqualTo("NO_ACTIVE_CLEARANCE_POLICY");
    assertThat(saved.getValue().getPolicy()).isNull();
  }

  @Test
  void existingEvaluationIsIdempotentAndMissingFinanceAccountFailsClosed() {
    StudentFinancialClearanceRequestedEvent request = request();
    StudentFinancialClearanceEvaluation existing = mock(StudentFinancialClearanceEvaluation.class);
    when(evaluations.findByRequestEventIdAndDeletedAtIsNull(request.eventId()))
        .thenReturn(Optional.of(existing));
    assertThat(service.evaluate(request)).isSameAs(existing);
    verifyNoInteractions(accounts, collections, outbox);

    StudentFinancialClearanceRequestedEvent missingAccount = request();
    when(evaluations.findByRequestEventIdAndDeletedAtIsNull(missingAccount.eventId()))
        .thenReturn(Optional.empty());
    when(accounts.findByStudentIdAndDeletedAtIsNull(missingAccount.studentId()))
        .thenReturn(Optional.empty());
    assertThatThrownBy(() -> service.evaluate(missingAccount))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("no Finance account");
  }

  @Test
  void outstandingBalanceAndAmbiguousPoliciesAreEvaluatedDeterministically() {
    StudentFinancialClearanceRequestedEvent request = request();
    UUID accountId = UUID.randomUUID();
    StudentFinancialClearancePolicy period =
        activePolicy(request.academicPeriodId(), new BigDecimal("25.00"));
    when(evaluations.findByRequestEventIdAndDeletedAtIsNull(request.eventId()))
        .thenReturn(Optional.empty());
    when(accounts.findByStudentIdAndDeletedAtIsNull(request.studentId()))
        .thenReturn(Optional.of(account));
    when(account.getId()).thenReturn(accountId);
    when(collections.baseBalance(accountId)).thenReturn(new BigDecimal("25.01"));
    when(policies.findAllByStatusAndDeletedAtIsNull(StudentFinancialClearancePolicy.Status.ACTIVE))
        .thenReturn(List.of(period));
    retainSavedEvaluation();

    StudentFinancialClearanceEvaluation result = service.evaluate(request);
    assertThat(result.isCleared()).isFalse();
    assertThat(result.getClearanceCode()).isEqualTo("OUTSTANDING_BALANCE");

    StudentFinancialClearanceRequestedEvent ambiguous = request();
    when(evaluations.findByRequestEventIdAndDeletedAtIsNull(ambiguous.eventId()))
        .thenReturn(Optional.empty());
    when(accounts.findByStudentIdAndDeletedAtIsNull(ambiguous.studentId()))
        .thenReturn(Optional.of(account));
    when(policies.findAllByStatusAndDeletedAtIsNull(StudentFinancialClearancePolicy.Status.ACTIVE))
        .thenReturn(
            List.of(
                activePolicy(ambiguous.academicPeriodId(), BigDecimal.ZERO),
                activePolicy(ambiguous.academicPeriodId(), BigDecimal.TEN)));
    assertThatThrownBy(() -> service.evaluate(ambiguous))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("equally specific");
  }

  @Test
  void policyAdministrationRejectsDuplicatesOverlappingActivationAndMissingRecords() {
    UUID actor = UUID.randomUUID();
    StudentFinancialClearanceService.CreatePolicy command =
        new StudentFinancialClearanceService.CreatePolicy(
            "REG-2026", "Registration", UUID.randomUUID(), BigDecimal.ZERO, NOW, null);
    when(policies.findByCodeIgnoreCaseAndDeletedAtIsNull(command.code()))
        .thenReturn(Optional.of(mock(StudentFinancialClearancePolicy.class)));
    assertThatThrownBy(() -> service.create(command, actor))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("already exists");

    UUID policyId = UUID.randomUUID();
    StudentFinancialClearancePolicy draft =
        new StudentFinancialClearancePolicy(
            "NEW",
            "New",
            command.academicPeriodId(),
            BigDecimal.ZERO,
            NOW,
            null,
            actor,
            NOW.minusSeconds(1));
    when(policies.findById(policyId)).thenReturn(Optional.of(draft));
    when(policies.findAllByStatusAndDeletedAtIsNull(StudentFinancialClearancePolicy.Status.ACTIVE))
        .thenReturn(List.of(activePolicy(command.academicPeriodId(), BigDecimal.ZERO)));
    assertThatThrownBy(
            () ->
                service.activate(
                    policyId,
                    new StudentFinancialClearanceService.Decision("reviewed"),
                    UUID.randomUUID()))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("Retire the active");
    assertThatThrownBy(
            () ->
                service.retire(
                    UUID.randomUUID(),
                    new StudentFinancialClearanceService.Decision("retired"),
                    UUID.randomUUID()))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("not found");
  }

  private StudentFinancialClearancePolicy activePolicy(UUID periodId, BigDecimal threshold) {
    var policy =
        new StudentFinancialClearancePolicy(
            "P-" + UUID.randomUUID(),
            "Policy",
            periodId,
            threshold,
            NOW.minusSeconds(60),
            null,
            UUID.randomUUID(),
            NOW.minusSeconds(120));
    policy.activate(UUID.randomUUID(), "Independently verified.", NOW.minusSeconds(30));
    return policy;
  }

  private void retainSavedEvaluation() {
    when(evaluations.saveAndFlush(any(StudentFinancialClearanceEvaluation.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));
  }

  private StudentFinancialClearanceRequestedEvent request() {
    return new StudentFinancialClearanceRequestedEvent(
        UUID.randomUUID(),
        StudentFinancialClearanceRequestedEvent.CURRENT_SCHEMA_VERSION,
        NOW,
        UUID.randomUUID(),
        UUID.randomUUID(),
        "R260001A",
        UUID.randomUUID(),
        UUID.randomUUID());
  }
}
