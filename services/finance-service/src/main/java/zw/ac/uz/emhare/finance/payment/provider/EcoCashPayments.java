package zw.ac.uz.emhare.finance.payment.provider;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import zw.ac.uz.emhare.common.persistence.RegisterQuery;
import zw.ac.uz.emhare.common.persistence.RegisterReader;
import zw.ac.uz.emhare.finance.payment.FinanceApplicationPaymentService;
import zw.ac.uz.emhare.finance.payment.application.command.ConfirmApplicationPaymentCommand;
import zw.ac.uz.emhare.finance.payment.domain.model.*;
import zw.ac.uz.emhare.finance.payment.infrastructure.persistence.*;

@Service
public class EcoCashPayments {
  public record Status(
      boolean available, String state, String phoneEnding, UUID attemptId, long remainingMillis) {}

  private record Reservation(EcoCashAttempt attempt, boolean newCharge) {}

  private final ApplicationPaymentDefaultsService defaults;
  private final EcoCashAttemptRepository attempts;
  private final ApplicationPaymentReferenceRepository references;
  private final ApplicationPaymentRepository payments;
  private final EcoCashOnlinePayments provider;
  private final FinanceApplicationPaymentService finance;
  private final TransactionTemplate transactions;
  private final RegisterReader reader;
  private final Clock clock;

  public EcoCashPayments(
      ApplicationPaymentDefaultsService defaults,
      EcoCashAttemptRepository attempts,
      ApplicationPaymentReferenceRepository references,
      ApplicationPaymentRepository payments,
      EcoCashOnlinePayments provider,
      FinanceApplicationPaymentService finance,
      org.springframework.transaction.PlatformTransactionManager transactionManager,
      Clock clock,
      RegisterReader reader) {
    this.reader = reader;
    this.defaults = defaults;
    this.attempts = attempts;
    this.references = references;
    this.payments = payments;
    this.provider = provider;
    this.finance = finance;
    this.transactions = new TransactionTemplate(transactionManager);
    this.transactions.setPropagationBehavior(
        org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    this.clock = clock;
  }

  public Status status(UUID application, UUID user) {
    var reference =
        references
            .findBySourceApplicationIdAndDeletedAtIsNull(application)
            .filter(r -> r.isOwnedByKeycloakUser(user))
            .orElseThrow(EcoCashPayments::missingReference);
    var attempt = latest(reference);
    return view(reference, attempt);
  }

  public Status start(UUID application, UUID user, UUID requestId, String phone, String payerName) {
    return start(application, user, requestId, phone, payerName, null);
  }

  @org.springframework.scheduling.annotation.Scheduled(fixedDelay = 1000)
  @org.springframework.transaction.annotation.Transactional
  public void expirePrompts() {
    attempts
        .lockExpiredPrompts(clock.instant().minus(EcoCashAttempt.PROMPT_WINDOW))
        .forEach(attempt -> attempt.record("TIMEOUT", null));
  }

  public Status start(
      UUID application, UUID user, UUID requestId, String phone, String payerName, UUID retryOf) {
    if (requestId == null)
      throw new IllegalArgumentException("Payment request identifier is required.");
    if (retryOf != null) {
      var prior = transactions.execute(tx -> latest(owned(application, user)));
      if (!matchesTimeout(prior, retryOf)) return status(application, user);
      // Never hold a database lock across the gateway round trip. Check again under lock below.
      var evidence = provider.lookup(prior);
      var checked = record(application, prior, evidence);
      if (!"TIMEOUT".equals(checked.state())) return checked;
      if (!evidence.verifiedSubscriberPause())
        throw new IllegalStateException(
            "EcoCash could not verify the previous request. Check its status before trying again.");
    }
    var reservation =
        transactions.execute(
            tx -> {
              var reference = owned(application, user);
              var previous =
                  attempts
                      .findByPaymentReferenceIdAndRequestId(reference.getId(), requestId)
                      .orElse(null);
              if (previous != null) return new Reservation(previous, false);
              var current = latest(reference);
              if (retryOf != null) {
                if (!matchesTimeout(current, retryOf)) return new Reservation(current, false);
                if (current.providerReference() != null)
                  throw new IllegalStateException(
                      "Finance must review the earlier EcoCash reference first.");
              } else if (current != null && current.unresolved()) {
                return new Reservation(current, false);
              }
              if (attempts.existsByPaymentReferenceIdAndState(
                  reference.getId(), "RECONCILIATION_REQUIRED"))
                throw new IllegalStateException(
                    "Finance must review the previous EcoCash payment first.");
              if (!canStart(reference))
                throw new IllegalStateException("This application fee cannot be paid by EcoCash.");
              var attempt =
                  new EcoCashAttempt(
                      reference.getId(),
                      requestId,
                      reference.reserveAttemptReference(),
                      reference.getAmountDue(),
                      reference.getCurrencyCode(),
                      phone);
              return new Reservation(attempts.saveAndFlush(attempt), true);
            });
    // The reservation commits before the charge. A lost reply can only trigger an enquiry.
    if (!reservation.newCharge()) return status(application, user);
    return record(
        application, reservation.attempt(), provider.initiate(reservation.attempt(), payerName));
  }

  public Status check(UUID application, UUID user) {
    var attempt = transactions.execute(tx -> latest(owned(application, user)));
    if (attempt == null || !attempt.unresolved()) return status(application, user);
    return record(application, attempt, provider.lookup(attempt));
  }

  public record ReconciliationItem(
      UUID id,
      String reference,
      String correlator,
      String providerReference,
      String phoneEnding,
      java.math.BigDecimal amount,
      String currency,
      String state) {}

  public record ReconciliationPage(List<ReconciliationItem> items, long totalElements) {}

  @org.springframework.transaction.annotation.Transactional(readOnly = true)
  public ReconciliationPage awaitingReconciliation(
      int page, int size, Map<String, String> parameters) {
    var result =
        reader.read(
            EcoCashAttempt.class,
            "from EcoCashAttempt r where r.state in ('PENDING','TIMEOUT','RECONCILIATION_REQUIRED')",
            Map.of(),
            Map.of(
                "reference",
                List.of("r.referenceCode"),
                "amount",
                List.of("r.amount", "r.currency"),
                "state",
                List.of("r.state"),
                "correlator",
                List.of("r.correlator"),
                "providerReference",
                List.of("r.providerReference"),
                "phoneEnding",
                List.of("right(r.subscriber,4)")),
            "r.createdAt",
            parameters,
            RegisterQuery.page(page, size));
    return new ReconciliationPage(
        result.stream()
            .map(
                attempt ->
                    new ReconciliationItem(
                        attempt.getId(),
                        attempt.referenceCode(),
                        attempt.correlator(),
                        attempt.providerReference(),
                        attempt.phoneEnding(),
                        attempt.amount(),
                        attempt.currency(),
                        attempt.state()))
            .toList(),
        result.getTotalElements());
  }

  public void verifyNotification(String correlator) {
    attempts
        .findByCorrelator(correlator)
        .filter(EcoCashAttempt::acceptsProviderEvidence)
        .ifPresent(attempt -> checkForAccounts(attempt.getId()));
  }

  public Status checkForAccounts(UUID attemptId) {
    var attempt =
        attempts
            .findById(attemptId)
            .orElseThrow(() -> new IllegalArgumentException("EcoCash attempt not found."));
    var reference =
        references
            .findById(attempt.paymentReferenceId())
            .orElseThrow(EcoCashPayments::missingReference);
    if (!attempt.acceptsProviderEvidence()) return view(reference, attempt);
    return record(reference.getSourceApplicationId(), attempt, provider.lookup(attempt));
  }

  private Status record(
      UUID application, EcoCashAttempt sent, EcoCashOnlinePayments.Result received) {
    return transactions.execute(
        tx -> {
          var reference =
              references
                  .lockByApplicationId(application)
                  .orElseThrow(EcoCashPayments::missingReference);
          var attempt = attempts.findById(sent.getId()).orElseThrow();
          if (!reference.getId().equals(attempt.paymentReferenceId())) throw missingReference();
          if (!attempt.acceptsProviderEvidence()) return view(reference, attempt);
          // A delayed lookup or callback must never reopen an obsolete prompt.
          if ("PAID_ELSEWHERE".equals(attempt.state()) && !"CONFIRMED".equals(received.state()))
            return view(reference, attempt);
          var result = received;
          if ("CONFIRMED".equals(result.state())) {
            var existing =
                payments.findByProviderCodeAndProviderTransactionReference(
                    "ECOCASH", result.providerReference());
            String fingerprint = "ECOCASH:" + attempt.correlator();
            if (existing.isPresent()
                    && !existing
                        .get()
                        .matches(application, attempt.amount(), attempt.currency(), fingerprint)
                || existing.isEmpty() && reference.getStatus() != PaymentReferenceStatus.PENDING) {
              result =
                  new EcoCashOnlinePayments.Result(
                      "RECONCILIATION_REQUIRED", result.providerReference());
            } else {
              finance.confirmReconciledPayment(
                  new ConfirmApplicationPaymentCommand(
                      application,
                      "ECOCASH",
                      result.providerReference(),
                      attempt.amount(),
                      attempt.currency(),
                      clock.instant(),
                      fingerprint));
            }
          }
          if ("PENDING".equals(result.state()) && attempt.timedOut(clock.instant()))
            result = new EcoCashOnlinePayments.Result("TIMEOUT", null);
          // A verified UAT pause leaves the attempt unresolved and blocks another charge.
          // Never overwrite an existing provider reference on the strength of a pause.
          if (!"RECONCILIATION_REQUIRED".equals(attempt.state())
              || !java.util.Set.of("PENDING", "FAILED").contains(result.state())
              || (result.verifiedSubscriberPause()
                  && attempt.providerReference() == null
                  && attempt.remainingMillis(clock.instant()) > 0
                  && acceptingPayment(reference)))
            attempt.record(result.state(), result.providerReference());
          return view(reference, attempt);
        });
  }

  private EcoCashAttempt latest(ApplicationPaymentReference reference) {
    return attempts
        .findFirstByPaymentReferenceIdOrderByCreatedAtDescIdDesc(reference.getId())
        .orElse(null);
  }

  private boolean matchesTimeout(EcoCashAttempt attempt, UUID retryOf) {
    return attempt != null && retryOf.equals(attempt.getId()) && attempt.timedOut(clock.instant());
  }

  private boolean canStart(ApplicationPaymentReference reference) {
    return defaults.mobileAvailable(reference.getCurrencyCode()) && acceptingPayment(reference);
  }

  private boolean acceptingPayment(ApplicationPaymentReference reference) {
    return reference.getStatus() == PaymentReferenceStatus.PENDING
        && (reference.getExpiresAt() == null || reference.getExpiresAt().isAfter(clock.instant()));
  }

  private Status view(ApplicationPaymentReference reference, EcoCashAttempt attempt) {
    var now = clock.instant();
    return new Status(
        canStart(reference),
        attempt == null ? null : attempt.timedOut(now) ? "TIMEOUT" : attempt.state(),
        attempt == null ? null : attempt.phoneEnding(),
        attempt == null ? null : attempt.getId(),
        attempt == null ? 0 : attempt.remainingMillis(now));
  }

  private ApplicationPaymentReference owned(UUID application, UUID user) {
    return references
        .lockByApplicationId(application)
        .filter(r -> r.isOwnedByKeycloakUser(user))
        .orElseThrow(EcoCashPayments::missingReference);
  }

  private static IllegalArgumentException missingReference() {
    return new IllegalArgumentException("Payment reference not found.");
  }
}
