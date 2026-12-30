package zw.ac.uz.emhare.finance.payment.api.controller;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.UUID;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import zw.ac.uz.emhare.common.security.permission.*;
import zw.ac.uz.emhare.finance.payment.provider.EcoCashPayments;

@RestController
@PermissionGroup(code = "FINANCE_APPLICATION_PAYMENTS", name = "Application payments")
@RequestMapping(
    "/api/finance/application-payment-references/by-application/{applicationId}/ecocash")
public class EcoCashApplicationPaymentController {
  public record Charge(
      @NotNull UUID requestId, @NotBlank @Size(max = 32) String mobileNumber, UUID retryOf) {}

  private final EcoCashPayments payments;

  public EcoCashApplicationPaymentController(EcoCashPayments payments) {
    this.payments = payments;
  }

  @SelfServiceEndpoint
  @GetMapping
  public EcoCashPayments.Status status(
      @PathVariable UUID applicationId, JwtAuthenticationToken authentication) {
    return payments.status(applicationId, UUID.fromString(authentication.getToken().getSubject()));
  }

  @SelfServiceEndpoint
  @PostMapping
  public EcoCashPayments.Status start(
      @PathVariable UUID applicationId,
      JwtAuthenticationToken authentication,
      @Valid @RequestBody Charge charge) {
    String name = authentication.getToken().getClaimAsString("name");
    return payments.start(
        applicationId,
        UUID.fromString(authentication.getToken().getSubject()),
        charge.requestId(),
        charge.mobileNumber(),
        name == null || name.isBlank() ? "Applicant" : name.strip(),
        charge.retryOf());
  }

  @SelfServiceEndpoint
  @PostMapping("/check")
  public EcoCashPayments.Status check(
      @PathVariable UUID applicationId, JwtAuthenticationToken authentication) {
    return payments.check(applicationId, UUID.fromString(authentication.getToken().getSubject()));
  }
}
