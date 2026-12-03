package zw.ac.uz.emhare.finance.billing.api.controller;

import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import zw.ac.uz.emhare.common.security.EmhareCurrentUserResolver;
import zw.ac.uz.emhare.common.security.permission.PermissionGroup;
import zw.ac.uz.emhare.common.security.permission.PermissionRisk;
import zw.ac.uz.emhare.common.security.permission.RequiresPermission;
import zw.ac.uz.emhare.finance.billing.*;
import zw.ac.uz.emhare.finance.billing.api.model.*;
import zw.ac.uz.emhare.finance.billing.api.model.FinanceBillingApiModels.*;

/**
 * @author Tinashe K
 */
@RestController
@PermissionGroup(code = "FINANCE_BILLING", name = "Billing")
@RequestMapping("/api/finance/billing")
public class FinanceBillingController {
  private final GovernedFinanceBillingService service;
  private final EmhareCurrentUserResolver currentUserResolver;

  public FinanceBillingController(
      GovernedFinanceBillingService service, EmhareCurrentUserResolver currentUserResolver) {
    this.service = service;
    this.currentUserResolver = currentUserResolver;
  }

  @RequiresPermission(value = "FINANCE_BILLING_READ", name = "View billing")
  @GetMapping
  public BillingRegister register() {
    return service.register();
  }

  @RequiresPermission(
      value = "FINANCE_BILLING_EVENT_CREATE",
      name = "Create billing events",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/events")
  public BillingEventSummary create(
      Authentication authentication, @Valid @RequestBody CreateBillingEvent request) {
    return service.create(request, actor(authentication));
  }

  @RequiresPermission(
      value = "FINANCE_BILLING_EVENT_APPROVE",
      name = "Approve or reject billing events",
      risk = PermissionRisk.CRITICAL)
  @PostMapping("/events/{id}/{action:approve|reject}")
  public BillingEventSummary decide(
      Authentication authentication,
      @PathVariable UUID id,
      @PathVariable String action,
      @Valid @RequestBody BillingDecision request) {
    return service.decide(id, "approve".equals(action), request, actor(authentication));
  }

  @RequiresPermission(
      value = "FINANCE_INVOICE_POST",
      name = "Post invoices",
      risk = PermissionRisk.CRITICAL)
  @PostMapping("/invoices")
  public InvoiceSummary post(
      Authentication authentication, @Valid @RequestBody PostInvoice request) {
    return service.post(request, actor(authentication));
  }

  @RequiresPermission(
      value = "FINANCE_BILLING_POLICY_CREATE",
      name = "Create billing policies",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/policies")
  public BillingPolicySummary createPolicy(
      Authentication authentication, @Valid @RequestBody CreateBillingPolicy request) {
    return service.createPolicy(request, actor(authentication));
  }

  @RequiresPermission(
      value = "FINANCE_BILLING_POLICY_APPROVE",
      name = "Activate or retire billing policies",
      risk = PermissionRisk.CRITICAL)
  @PostMapping("/policies/{id}/{action:activate|retire}")
  public BillingPolicySummary movePolicy(
      Authentication authentication,
      @PathVariable UUID id,
      @PathVariable String action,
      @Valid @RequestBody BillingDecision request) {
    return service.movePolicy(id, action, request, actor(authentication));
  }

  private UUID actor(Authentication authentication) {
    return currentUserResolver
        .fromAuthentication(authentication)
        .orElseThrow(() -> new IllegalStateException("Authenticated user is required."))
        .auditUserId();
  }
}
