package zw.ac.uz.emhare.finance.payment.provider.api.model;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import zw.ac.uz.emhare.finance.payment.provider.*;

/**
 * @author Tinashe K
 */
public final class ApplicationPaymentCheckoutResponses {
  private ApplicationPaymentCheckoutResponses() {}

  public record PaymentOptions(
      boolean proofOfPaymentUploadAvailable,
      OnlinePayment onlinePayment,
      EcoCashPayments.Status ecoCash,
      boolean zimSwitch,
      Map<String, UUID> logos) {
    public PaymentOptions(boolean proofOfPaymentUploadAvailable, OnlinePayment onlinePayment) {
      this(proofOfPaymentUploadAvailable, onlinePayment, null, false, Map.of());
    }
  }

  public record OnlinePayment(boolean available, String availabilityMessage) {}

  public record HostedCheckout(
      UUID attemptId,
      String embeddedCheckoutUrl,
      String returnMessageOrigin,
      Map<String, String> formParameters,
      Instant expiresAt) {}
}
