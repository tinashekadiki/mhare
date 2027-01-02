package zw.ac.uz.emhare.finance.collections.api.controller;

import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import zw.ac.uz.emhare.common.security.EmhareCurrentUserResolver;
import zw.ac.uz.emhare.common.security.RegistrationNumberLookup;
import zw.ac.uz.emhare.common.security.permission.PermissionGroup;
import zw.ac.uz.emhare.common.security.permission.PermissionRisk;
import zw.ac.uz.emhare.common.security.permission.RequiresPermission;
import zw.ac.uz.emhare.finance.collections.*;
import zw.ac.uz.emhare.finance.collections.api.model.*;
import zw.ac.uz.emhare.finance.collections.api.model.FinanceCollectionsApiModels.*;
import zw.ac.uz.emhare.finance.collections.infrastructure.persistence.StudentAccountRegister;
import zw.ac.uz.emhare.finance.collections.infrastructure.persistence.StudentAccountRegister.*;

/**
 * @author Tinashe K
 */
@RestController
@PermissionGroup(code = "FINANCE_COLLECTIONS", name = "Collections")
@RequestMapping("/api/finance/collections")
public class FinanceCollectionsController {
  private final GovernedFinanceCollectionsService service;
  private final StudentAccountRegister accountRegister;
  private final EmhareCurrentUserResolver currentUserResolver;

  public FinanceCollectionsController(
      GovernedFinanceCollectionsService service,
      EmhareCurrentUserResolver currentUserResolver,
      StudentAccountRegister accountRegister) {
    this.accountRegister = accountRegister;
    this.service = service;
    this.currentUserResolver = currentUserResolver;
  }

  @RequiresPermission(
      value = "FINANCE_STUDENT_ACCOUNT_READ",
      name = "View student accounts and statements")
  @GetMapping({"/registers/studentFinanceAccounts", "/accounts"})
  @RegistrationNumberLookup
  public Page<StudentAccountSummary> accounts(
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "25") int size,
      @RequestParam Map<String, String> parameters) {
    return accountRegister.accounts(page, size, parameters);
  }

  @RequiresPermission(
      value = "FINANCE_STUDENT_ACCOUNT_READ",
      name = "View student accounts and statements")
  @GetMapping("/lookups/studentFinanceAccounts")
  @RegistrationNumberLookup
  public Page<Choice> accountLookup(
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "25") int size,
      @RequestParam(required = false) List<UUID> ids,
      @RequestParam Map<String, String> parameters) {
    return accountRegister.lookup(page, size, ids, parameters);
  }

  @RequiresPermission(
      value = "FINANCE_STUDENT_ACCOUNT_READ",
      name = "View student accounts and statements")
  @GetMapping("/accounts/totals")
  public Totals accountTotals() {
    return accountRegister.totals();
  }

  @RequiresPermission(
      value = "FINANCE_STUDENT_ACCOUNT_READ",
      name = "View student accounts and statements")
  @GetMapping("/accounts/count")
  public long accountCount() {
    return accountRegister.count();
  }

  @RequiresPermission(
      value = "FINANCE_STUDENT_ACCOUNT_READ",
      name = "View student accounts and statements")
  @GetMapping("/accounts/{id}/statement")
  public Statement statement(
      @PathVariable UUID id,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "25") int size,
      @RequestParam Map<String, String> parameters) {
    return accountRegister.statement(id, page, size, parameters);
  }

  @RequiresPermission(
      value = "FINANCE_EXCHANGE_RATE_CREATE",
      name = "Capture exchange rates",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/exchange-rates")
  public ExchangeRateSummary createRate(
      Authentication authentication, @Valid @RequestBody CreateExchangeRate request) {
    return service.createRate(request, actor(authentication));
  }

  @RequiresPermission(
      value = "FINANCE_EXCHANGE_RATE_APPROVE",
      name = "Approve or retire exchange rates",
      risk = PermissionRisk.CRITICAL)
  @PostMapping("/exchange-rates/{id}/{action:approve|retire}")
  public ExchangeRateSummary moveRate(
      Authentication authentication,
      @PathVariable UUID id,
      @PathVariable String action,
      @Valid @RequestBody ControlledDecision request) {
    return service.moveRate(id, action, request, actor(authentication));
  }

  @RequiresPermission(
      value = "FINANCE_PAYMENT_CAPTURE",
      name = "Capture payments",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/payments")
  public PaymentSummary capture(
      Authentication authentication, @Valid @RequestBody CapturePayment request) {
    return service.capture(request, actor(authentication));
  }

  @RequiresPermission(
      value = "FINANCE_PAYMENT_APPLY_RATE",
      name = "Apply exchange rates to payments",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/payments/{id}/apply-rate")
  public PaymentSummary applyRate(
      Authentication authentication, @PathVariable UUID id, @RequestParam long expectedVersion) {
    return service.applyRate(id, expectedVersion, actor(authentication));
  }

  @RequiresPermission(
      value = "FINANCE_PAYMENT_RECONCILE",
      name = "Reconcile or reject payments",
      risk = PermissionRisk.CRITICAL)
  @PostMapping("/payments/{id}/{action:reconcile|reject}")
  public PaymentSummary decidePayment(
      Authentication authentication,
      @PathVariable UUID id,
      @PathVariable String action,
      @Valid @RequestBody ControlledDecision request) {
    return service.decidePayment(id, action, request, actor(authentication));
  }

  @RequiresPermission(
      value = "FINANCE_PAYMENT_SUSPENSE_RESOLVE",
      name = "Resolve suspense payments",
      risk = PermissionRisk.CRITICAL)
  @PostMapping("/payments/{id}/resolve-suspense")
  public PaymentSummary resolveSuspense(
      Authentication authentication,
      @PathVariable UUID id,
      @Valid @RequestBody ResolveSuspense request) {
    return service.resolveSuspense(id, request, actor(authentication));
  }

  @RequiresPermission(
      value = "FINANCE_PAYMENT_ALLOCATE",
      name = "Allocate payments to charges",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/payments/{id}/allocations")
  public AllocationSummary allocate(
      Authentication authentication,
      @PathVariable UUID id,
      @Valid @RequestBody AllocatePayment request) {
    return service.allocate(id, request, actor(authentication));
  }

  @RequiresPermission(
      value = "FINANCE_PAYMENT_ALLOCATION_REVERSE",
      name = "Reverse payment allocations",
      risk = PermissionRisk.CRITICAL)
  @PostMapping("/allocations/{id}/reverse")
  public AllocationSummary reverseAllocation(
      Authentication authentication,
      @PathVariable UUID id,
      @Valid @RequestBody ControlledDecision request) {
    return service.reverseAllocation(id, request, actor(authentication));
  }

  @RequiresPermission(
      value = "FINANCE_PAYMENT_REVERSE",
      name = "Reverse payments",
      risk = PermissionRisk.CRITICAL)
  @PostMapping("/payments/{id}/reverse")
  public PaymentSummary reversePayment(
      Authentication authentication,
      @PathVariable UUID id,
      @Valid @RequestBody ControlledDecision request) {
    return service.reversePayment(id, request, actor(authentication));
  }

  @RequiresPermission(
      value = "FINANCE_CREDIT_NOTE_CREATE",
      name = "Create credit notes",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/credit-notes")
  public CreditNoteSummary createCreditNote(
      Authentication authentication, @Valid @RequestBody CreateCreditNote request) {
    return service.createCreditNote(request, actor(authentication));
  }

  @RequiresPermission(
      value = "FINANCE_CREDIT_NOTE_POST",
      name = "Post credit notes",
      risk = PermissionRisk.CRITICAL)
  @PostMapping("/credit-notes/{id}/post")
  public CreditNoteSummary postCreditNote(
      Authentication authentication,
      @PathVariable UUID id,
      @Valid @RequestBody ControlledDecision request) {
    return service.postCreditNote(id, request, actor(authentication));
  }

  private UUID actor(Authentication authentication) {
    return currentUserResolver
        .fromAuthentication(authentication)
        .orElseThrow(() -> new IllegalStateException("Authenticated user is required."))
        .auditUserId();
  }
}
