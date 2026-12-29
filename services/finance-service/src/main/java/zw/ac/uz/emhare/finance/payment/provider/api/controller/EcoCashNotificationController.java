package zw.ac.uz.emhare.finance.payment.provider.api.controller;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import zw.ac.uz.emhare.common.security.permission.PublicEndpoint;
import zw.ac.uz.emhare.finance.payment.provider.EcoCashPayments;

/** Author: Tinashe K */
@RestController
public class EcoCashNotificationController {
  private final EcoCashPayments payments;

  public EcoCashNotificationController(EcoCashPayments payments) {
    this.payments = payments;
  }

  public record Notification(String clientCorrelator) {}

  @PublicEndpoint(
      "Unsigned EcoCash notifications can only request an authenticated provider enquiry.")
  @PostMapping("/api/finance/application-payment-returns/ecocash/notify")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void receive(@RequestBody Notification notification) {
    String correlator = notification.clientCorrelator();
    if (correlator != null && correlator.matches("[a-f0-9]{8}(-[a-f0-9]{4}){3}-[a-f0-9]{12}"))
      payments.verifyNotification(correlator);
  }
}
