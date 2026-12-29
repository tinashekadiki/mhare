package zw.ac.uz.emhare.finance.payment.provider;

import java.time.Clock;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import zw.ac.uz.emhare.finance.payment.FinanceApplicationPaymentService;
import zw.ac.uz.emhare.finance.payment.application.command.ConfirmApplicationPaymentCommand;
import zw.ac.uz.emhare.finance.payment.domain.model.*;
import zw.ac.uz.emhare.finance.payment.infrastructure.persistence.ApplicationPaymentReferenceRepository;
import zw.ac.uz.emhare.finance.payment.provider.infrastructure.persistence.ApplicationPaymentProviderAttemptRepository;
import zw.ac.uz.emhare.finance.payment.provider.infrastructure.persistence.model.ApplicationPaymentProviderAttempt;

/**
 * @author Tinashe K
 */
@Service
public class ZimSwitchPayments {
  public record Checkout(String checkoutId, String integrity, String brands) {}

  public record Result(boolean confirmed) {}

  private final ApplicationPaymentReferenceRepository references;
  private final ApplicationPaymentProviderAttemptRepository attempts;
  private final ApplicationPaymentDefaultsService defaults;
  private final ZimSwitchClient client;
  private final FinanceApplicationPaymentService finance;
  private final Clock clock;

  ZimSwitchPayments(
      ApplicationPaymentReferenceRepository references,
      ApplicationPaymentProviderAttemptRepository attempts,
      ApplicationPaymentDefaultsService defaults,
      ZimSwitchClient client,
      FinanceApplicationPaymentService finance,
      Clock clock) {
    this.references = references;
    this.attempts = attempts;
    this.defaults = defaults;
    this.client = client;
    this.finance = finance;
    this.clock = clock;
  }

  private ApplicationPaymentReference owned(UUID application, UUID user) {
    return references
        .lockByApplicationId(application)
        .filter(f -> f.isOwnedByKeycloakUser(user))
        .orElseThrow(() -> new IllegalArgumentException("Payment reference not found."));
  }

  @Transactional
  public Checkout start(UUID application, UUID user) {
    var fee = owned(application, user);
    if (fee.getStatus() != PaymentReferenceStatus.PENDING
        || !defaults.switchAvailable(fee.getCurrencyCode()))
      throw new IllegalStateException("ZimSwitch is unavailable for this fee.");
    var settings = defaults.switchSettings();
    var reference = fee.reserveAttemptReference();
    var checkout = client.prepare(settings, reference, fee.getAmountDue(), fee.getCurrencyCode());
    var trace = UUID.randomUUID().toString();
    var attempt =
        new ApplicationPaymentProviderAttempt(
            fee,
            "ZIMSWITCH",
            trace,
            reference,
            CbzIveriLiteCheckoutService.sha256(UUID.randomUUID().toString()),
            fee.getCurrencyCode(),
            fee.getAmountDue(),
            PaymentConnections.SWITCH_TEST,
            clock.instant().plusSeconds(1800));
    attempt.attachCheckout(checkout.id());
    attempts.saveAndFlush(attempt);
    return new Checkout(checkout.id(), checkout.integrity(), settings.connection().get("brands"));
  }

  @Transactional
  public Result check(UUID application, UUID user, String id) {
    var fee = owned(application, user);
    var attempt =
        attempts
            .findBySourceApplicationIdAndProviderCodeAndCheckoutIdAndDeletedAtIsNull(
                application, "ZIMSWITCH", id)
            .orElseThrow(() -> new IllegalArgumentException("Checkout not found."));
    if ("CONFIRMED".equals(attempt.getStatus())) return new Result(true);
    var settings = defaults.switchSettings();
    if (fee.getStatus() != PaymentReferenceStatus.PENDING || !settings.ready())
      return new Result(false);
    var providerId =
        client.verify(
            settings,
            attempt.getCheckoutId(),
            attempt.getMerchantReference(),
            attempt.getTransactionAmount(),
            attempt.getTransactionCurrencyCode());
    if (providerId == null) return new Result(false);
    var paid = clock.instant();
    finance.confirmReconciledPayment(
        new ConfirmApplicationPaymentCommand(
            application,
            "ZIMSWITCH",
            providerId,
            attempt.getTransactionAmount(),
            attempt.getTransactionCurrencyCode(),
            paid,
            "ZIMSWITCH:" + attempt.getMerchantTrace()));
    attempt.recordProviderReturn("CONFIRMED", providerId, "APPROVED", "Server verified", paid);
    attempts.saveAndFlush(attempt);
    return new Result(true);
  }
}
