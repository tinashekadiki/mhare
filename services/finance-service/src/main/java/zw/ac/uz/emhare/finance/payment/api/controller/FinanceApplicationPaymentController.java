package zw.ac.uz.emhare.finance.payment.api.controller;

import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import zw.ac.uz.emhare.common.security.permission.PermissionGroup;
import zw.ac.uz.emhare.common.security.permission.PermissionRisk;
import zw.ac.uz.emhare.common.security.permission.RequiresPermission;
import zw.ac.uz.emhare.common.security.permission.SelfServiceEndpoint;
import zw.ac.uz.emhare.finance.payment.*;
import zw.ac.uz.emhare.finance.payment.ApplicationPaymentReferenceSummary;
import zw.ac.uz.emhare.finance.payment.FinanceApplicationPaymentService;
import zw.ac.uz.emhare.finance.payment.api.model.*;
import zw.ac.uz.emhare.finance.payment.application.command.*;
import zw.ac.uz.emhare.finance.payment.application.command.ConfirmApplicationPaymentCommand;
import zw.ac.uz.emhare.finance.payment.application.command.CreateApplicationPaymentReferenceCommand;
import zw.ac.uz.emhare.finance.payment.provider.CbzIveriLiteCheckoutService;
import zw.ac.uz.emhare.finance.payment.provider.CbzIveriLiteReturnService;
import zw.ac.uz.emhare.finance.payment.provider.api.model.ApplicationPaymentCheckoutResponses.HostedCheckout;
import zw.ac.uz.emhare.finance.payment.provider.api.model.ApplicationPaymentCheckoutResponses.PaymentOptions;
import zw.ac.uz.emhare.finance.payment.provider.api.model.StartHostedCheckoutRequest;

@RestController
@PermissionGroup(code = "FINANCE_APPLICATION_PAYMENTS", name = "Application payments")
@RequestMapping
public class FinanceApplicationPaymentController {

  private final zw.ac.uz.emhare.finance.payment.provider.ApplicationPaymentDefaultsService defaults;
  private final FinanceApplicationPaymentService financeApplicationPaymentService;
  private final zw.ac.uz.emhare.finance.payment.provider.EcoCashPayments ecoCashPayments;
  private final CbzIveriLiteCheckoutService cbzIveriLiteCheckoutService;
  private final CbzIveriLiteReturnService cbzIveriLiteReturnService;

  public FinanceApplicationPaymentController(
      zw.ac.uz.emhare.finance.payment.provider.ApplicationPaymentDefaultsService defaults,
      FinanceApplicationPaymentService financeApplicationPaymentService,
      CbzIveriLiteCheckoutService cbzIveriLiteCheckoutService,
      CbzIveriLiteReturnService cbzIveriLiteReturnService,
      zw.ac.uz.emhare.finance.payment.provider.EcoCashPayments ecoCashPayments) {
    this.defaults = defaults;
    this.ecoCashPayments = ecoCashPayments;
    this.financeApplicationPaymentService = financeApplicationPaymentService;
    this.cbzIveriLiteCheckoutService = cbzIveriLiteCheckoutService;
    this.cbzIveriLiteReturnService = cbzIveriLiteReturnService;
  }

  @SelfServiceEndpoint
  @PostMapping("/internal/finance/application-payment-references")
  @ResponseStatus(HttpStatus.CREATED)
  public ApplicationPaymentReferenceSummary ensurePaymentReference(
      JwtAuthenticationToken authentication,
      @Valid @RequestBody CreateApplicationPaymentReferenceRequest request) {
    return financeApplicationPaymentService.ensurePaymentReference(
        new CreateApplicationPaymentReferenceCommand(
            request.applicationId(),
            request.applicantUserId(),
            authenticatedKeycloakUserId(authentication),
            request.amountDue(),
            request.currencyCode(),
            request.requiredForSubmission(),
            request.applicationNumber()));
  }

  @SelfServiceEndpoint
  @GetMapping("/api/finance/application-payment-references/by-application/{applicationId}")
  public ApplicationPaymentReferenceSummary findApplicantPaymentReference(
      JwtAuthenticationToken authentication, @PathVariable("applicationId") UUID applicationId) {
    return financeApplicationPaymentService.findApplicantPaymentReference(
        applicationId, authenticatedKeycloakUserId(authentication));
  }

  @SelfServiceEndpoint
  @GetMapping("/api/finance/payment-methods")
  public List<
          zw.ac.uz.emhare.finance.payment.provider.ApplicationPaymentDefaultsService.PaymentMethod>
      paymentMethods() {
    return defaults.activeMethods();
  }

  @SelfServiceEndpoint
  @GetMapping(
      "/api/finance/application-payment-references/by-application/{applicationId}/payment-options")
  public PaymentOptions findApplicantPaymentOptions(
      JwtAuthenticationToken authentication, @PathVariable("applicationId") UUID applicationId) {
    var mobile = ecoCashPayments.status(applicationId, authenticatedKeycloakUserId(authentication));
    var fee =
        financeApplicationPaymentService.findApplicantPaymentReference(
            applicationId, authenticatedKeycloakUserId(authentication));
    var options = cbzIveriLiteCheckoutService.paymentOptions(fee.currencyCode());
    boolean zimSwitch = defaults.switchAvailable(fee.currencyCode());
    return new PaymentOptions(
        options.proofOfPaymentUploadAvailable(),
        options.onlinePayment(),
        mobile,
        zimSwitch,
        defaults.logos(options.onlinePayment().available(), mobile.available(), zimSwitch));
  }

  @SelfServiceEndpoint
  @PostMapping(
      "/api/finance/application-payment-references/by-application/{applicationId}/online-checkouts")
  @ResponseStatus(HttpStatus.CREATED)
  public HostedCheckout startOnlineCheckout(
      JwtAuthenticationToken authentication,
      @PathVariable("applicationId") UUID applicationId,
      @Valid @RequestBody StartHostedCheckoutRequest request) {
    return cbzIveriLiteCheckoutService.startCheckout(
        applicationId, authenticatedKeycloakUserId(authentication), request.emailAddress());
  }

  @SelfServiceEndpoint
  @PostMapping(
      "/api/finance/application-payment-references/by-application/{applicationId}/online-checkouts/reconcile")
  public ApplicationPaymentReferenceSummary reconcileOnlineCheckout(
      JwtAuthenticationToken authentication,
      @PathVariable("applicationId") UUID applicationId,
      @RequestBody(required = false) ReconcileOnlineCheckoutRequest request) {
    return cbzIveriLiteReturnService.reconcileApplicantCheckout(
        applicationId,
        authenticatedKeycloakUserId(authentication),
        request == null ? null : request.attemptId());
  }

  @RequiresPermission(
      value = "FINANCE_APPLICATION_PAYMENT_READ",
      name = "View applicant payment references")
  @PostMapping("/internal/finance/application-payment-references/query")
  public List<ApplicationPaymentReferenceSummary> findPaymentReferencesForOperations(
      @Valid @RequestBody ApplicationPaymentReferenceQueryRequest request) {
    return financeApplicationPaymentService.findPaymentReferences(
        request.applicationIds().stream().toList());
  }

  @RequiresPermission(
      value = "FINANCE_APPLICATION_PAYMENT_CONFIRM",
      name = "Confirm reconciled applicant payments",
      risk = PermissionRisk.CRITICAL)
  @PostMapping("/api/finance/application-payment-references/reconciled-payments")
  public ApplicationPaymentReferenceSummary confirmReconciledPayment(
      @Valid @RequestBody ConfirmReconciledApplicationPaymentRequest request) {
    return financeApplicationPaymentService.confirmReconciledPayment(
        new ConfirmApplicationPaymentCommand(
            request.applicationId(),
            request.providerCode(),
            request.providerTransactionReference(),
            request.amount(),
            request.currencyCode(),
            request.paidAt(),
            request.providerEventFingerprint()));
  }

  @RequiresPermission(
      value = "FINANCE_APPLICATION_PAYMENT_READ",
      name = "View applicant payment references")
  @GetMapping("/api/finance/application-payment-references/lookup")
  public ApplicationPaymentReferenceSummary findByReference(
      @org.springframework.web.bind.annotation.RequestParam String reference) {
    return financeApplicationPaymentService.findByReferenceCode(reference);
  }

  @RequiresPermission(
      value = "FINANCE_APPLICATION_PAYMENT_READ",
      name = "View applicant payment references")
  @GetMapping("/api/finance/application-payment-references/ecocash-reconciliation")
  public zw.ac.uz.emhare.finance.payment.provider.EcoCashPayments.ReconciliationPage
      awaitingEcoCashReconciliation(
          @org.springframework.web.bind.annotation.RequestParam(defaultValue = "0")
              @jakarta.validation.constraints.Min(0) int page,
          @org.springframework.web.bind.annotation.RequestParam(defaultValue = "25") int size,
          @org.springframework.web.bind.annotation.RequestParam
              java.util.Map<String, String> parameters) {
    return ecoCashPayments.awaitingReconciliation(page, size, parameters);
  }

  @RequiresPermission(
      value = "FINANCE_APPLICATION_PAYMENT_CONFIRM",
      name = "Confirm reconciled applicant payments",
      risk = PermissionRisk.CRITICAL)
  @PostMapping(
      "/api/finance/application-payment-references/ecocash-reconciliation/{attemptId}/check")
  public zw.ac.uz.emhare.finance.payment.provider.EcoCashPayments.Status checkEcoCashForAccounts(
      @PathVariable UUID attemptId) {
    return ecoCashPayments.checkForAccounts(attemptId);
  }

  @SelfServiceEndpoint
  @PostMapping("/api/finance/application-payment-references/by-application/{applicationId}/receipt")
  public FinanceApplicationPaymentService.ReceiptView receipt(
      JwtAuthenticationToken authentication, @PathVariable UUID applicationId) {
    return financeApplicationPaymentService.requestReceipt(
        applicationId, authenticatedKeycloakUserId(authentication));
  }

  private UUID authenticatedKeycloakUserId(JwtAuthenticationToken authentication) {
    try {
      return UUID.fromString(authentication.getToken().getSubject());
    } catch (IllegalArgumentException exception) {
      throw new IllegalStateException("Authenticated Keycloak subject must be a UUID.", exception);
    }
  }
}
