package zw.ac.uz.emhare.finance.payment.api.controller;

import java.util.UUID;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import zw.ac.uz.emhare.common.security.permission.*;
import zw.ac.uz.emhare.finance.payment.provider.ZimSwitchPayments;

/**
 * @author Tinashe K
 */
@RestController
@PermissionGroup(code = "FINANCE_APPLICATION_PAYMENTS", name = "Application payments")
@RequestMapping(
    "/api/finance/application-payment-references/by-application/{applicationId}/zimswitch")
public class ZimSwitchPaymentController {
  private final ZimSwitchPayments payments;

  public ZimSwitchPaymentController(ZimSwitchPayments payments) {
    this.payments = payments;
  }

  @SelfServiceEndpoint
  @PostMapping
  public ZimSwitchPayments.Checkout start(
      @PathVariable UUID applicationId, JwtAuthenticationToken authentication) {
    return payments.start(applicationId, UUID.fromString(authentication.getToken().getSubject()));
  }

  @SelfServiceEndpoint
  @PostMapping("/check")
  public ZimSwitchPayments.Result check(
      @PathVariable UUID applicationId,
      JwtAuthenticationToken authentication,
      @RequestParam("id") String id) {
    return payments.check(
        applicationId, UUID.fromString(authentication.getToken().getSubject()), id);
  }
}
