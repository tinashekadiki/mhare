package zw.ac.uz.emhare.finance.clearance;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import zw.ac.uz.emhare.common.messaging.StudentFinancialClearanceRequestedEvent;
import zw.ac.uz.emhare.finance.clearance.domain.model.StudentFinancialClearanceEvaluation;
import zw.ac.uz.emhare.finance.clearance.domain.model.StudentFinancialClearancePolicy;
import zw.ac.uz.emhare.finance.clearance.infrastructure.persistence.StudentFinancialClearanceEvaluationRepository;
import zw.ac.uz.emhare.finance.clearance.infrastructure.persistence.StudentFinancialClearancePolicyRepository;
import zw.ac.uz.emhare.finance.collections.GovernedFinanceCollectionsService;
import zw.ac.uz.emhare.finance.integration.FinanceIntegrationOutboxService;
import zw.ac.uz.emhare.finance.student.domain.model.StudentFinanceAccount;
import zw.ac.uz.emhare.finance.student.infrastructure.persistence.StudentFinanceAccountRepository;

/** Governs Finance-owned registration clearance and its immutable evidence. @author Tinashe K */
@Service
public class StudentFinancialClearanceService {
  private final StudentFinancialClearancePolicyRepository policies;
  private final StudentFinancialClearanceEvaluationRepository evaluations;
  private final StudentFinanceAccountRepository accounts;
  private final GovernedFinanceCollectionsService collections;
  private final FinanceIntegrationOutboxService outbox;
  private final Clock clock;

  public StudentFinancialClearanceService(
      StudentFinancialClearancePolicyRepository policies,
      StudentFinancialClearanceEvaluationRepository evaluations,
      StudentFinanceAccountRepository accounts,
      GovernedFinanceCollectionsService collections,
      FinanceIntegrationOutboxService outbox,
      Clock clock) {
    this.policies = policies;
    this.evaluations = evaluations;
    this.accounts = accounts;
    this.collections = collections;
    this.outbox = outbox;
    this.clock = clock;
  }

  @Transactional(readOnly = true)
  public List<PolicySummary> policies() {
    return policies.findAllByDeletedAtIsNullOrderByRequestedAtDesc().stream()
        .map(this::summary)
        .toList();
  }

  @Transactional
  public PolicySummary create(CreatePolicy command, UUID actor) {
    if (policies.findByCodeIgnoreCaseAndDeletedAtIsNull(command.code()).isPresent()) {
      throw new IllegalStateException("Financial-clearance policy code already exists.");
    }
    return summary(
        policies.saveAndFlush(
            new StudentFinancialClearancePolicy(
                command.code(),
                command.name(),
                command.academicPeriodId(),
                command.maximumOutstandingBaseAmount(),
                command.validFrom(),
                command.validUntil(),
                actor,
                clock.instant())));
  }

  @Transactional
  public PolicySummary activate(UUID id, Decision command, UUID actor) {
    StudentFinancialClearancePolicy policy = requirePolicy(id);
    boolean activeForScope =
        policies
            .findAllByStatusAndDeletedAtIsNull(StudentFinancialClearancePolicy.Status.ACTIVE)
            .stream()
            .anyMatch(
                existing ->
                    java.util.Objects.equals(
                        existing.getAcademicPeriodId(), policy.getAcademicPeriodId()));
    if (activeForScope) {
      throw new IllegalStateException(
          "Retire the active financial-clearance policy for this scope before activating another.");
    }
    policy.activate(actor, command.reason(), clock.instant());
    return summary(policy);
  }

  @Transactional
  public PolicySummary retire(UUID id, Decision command, UUID actor) {
    StudentFinancialClearancePolicy policy = requirePolicy(id);
    policy.retire(actor, command.reason(), clock.instant());
    return summary(policy);
  }

  @Transactional
  public StudentFinancialClearanceEvaluation evaluate(
      StudentFinancialClearanceRequestedEvent request) {
    StudentFinancialClearanceEvaluation existing =
        evaluations.findByRequestEventIdAndDeletedAtIsNull(request.eventId()).orElse(null);
    if (existing != null) return existing;
    StudentFinanceAccount account =
        accounts
            .findByStudentIdAndDeletedAtIsNull(request.studentId())
            .orElseThrow(() -> new IllegalStateException("Student has no Finance account."));
    BigDecimal balance = collections.baseBalance(account.getId());
    Instant now = clock.instant();
    StudentFinancialClearancePolicy policy = effectivePolicy(request.academicPeriodId(), now);
    boolean cleared =
        policy != null && balance.compareTo(policy.getMaximumOutstandingBaseAmount()) <= 0;
    String code =
        policy == null ? "NO_ACTIVE_CLEARANCE_POLICY" : cleared ? "CLEARED" : "OUTSTANDING_BALANCE";
    String reason =
        policy == null
            ? "Finance has no active clearance policy for the requested academic period."
            : cleared
                ? "USD balance is within the approved registration-clearance threshold."
                : "USD balance exceeds the approved registration-clearance threshold.";
    StudentFinancialClearanceEvaluation evaluation =
        evaluations.saveAndFlush(
            new StudentFinancialClearanceEvaluation(
                request, account, policy, balance, cleared, code, reason, now));
    outbox.enqueueFinancialClearanceEvaluated(evaluation);
    return evaluation;
  }

  private StudentFinancialClearancePolicy effectivePolicy(UUID academicPeriodId, Instant at) {
    List<StudentFinancialClearancePolicy> matches =
        policies
            .findAllByStatusAndDeletedAtIsNull(StudentFinancialClearancePolicy.Status.ACTIVE)
            .stream()
            .filter(policy -> policy.effectiveFor(academicPeriodId, at))
            .sorted(Comparator.comparing(policy -> policy.getAcademicPeriodId() == null ? 1 : 0))
            .toList();
    if (matches.size() > 1
        && java.util.Objects.equals(
            matches.get(0).getAcademicPeriodId(), matches.get(1).getAcademicPeriodId())) {
      throw new IllegalStateException(
          "Multiple equally specific Finance clearance policies apply.");
    }
    return matches.isEmpty() ? null : matches.getFirst();
  }

  private StudentFinancialClearancePolicy requirePolicy(UUID id) {
    return policies
        .findById(id)
        .orElseThrow(
            () -> new IllegalArgumentException("Financial-clearance policy was not found."));
  }

  private PolicySummary summary(StudentFinancialClearancePolicy policy) {
    return new PolicySummary(
        policy.getId(),
        policy.getCode(),
        policy.getName(),
        policy.getAcademicPeriodId(),
        policy.getMaximumOutstandingBaseAmount(),
        policy.getValidFrom(),
        policy.getValidUntil(),
        policy.getStatus(),
        policy.getRequestedByUserId(),
        policy.getRequestedAt(),
        policy.getApprovedByUserId(),
        policy.getApprovedAt(),
        policy.getApprovalReason(),
        policy.getRetiredByUserId(),
        policy.getRetiredAt(),
        policy.getRetirementReason(),
        policy.getVersion());
  }

  public record CreatePolicy(
      String code,
      String name,
      UUID academicPeriodId,
      BigDecimal maximumOutstandingBaseAmount,
      Instant validFrom,
      Instant validUntil) {}

  public record Decision(String reason) {}

  public record PolicySummary(
      UUID id,
      String code,
      String name,
      UUID academicPeriodId,
      BigDecimal maximumOutstandingBaseAmount,
      Instant validFrom,
      Instant validUntil,
      StudentFinancialClearancePolicy.Status status,
      UUID requestedByUserId,
      Instant requestedAt,
      UUID approvedByUserId,
      Instant approvedAt,
      String approvalReason,
      UUID retiredByUserId,
      Instant retiredAt,
      String retirementReason,
      long version) {}
}
