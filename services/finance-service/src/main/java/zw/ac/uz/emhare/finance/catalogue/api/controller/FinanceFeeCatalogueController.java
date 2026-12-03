package zw.ac.uz.emhare.finance.catalogue.api.controller;

import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import zw.ac.uz.emhare.common.security.EmhareCurrentUserResolver;
import zw.ac.uz.emhare.common.security.permission.PermissionGroup;
import zw.ac.uz.emhare.common.security.permission.PermissionRisk;
import zw.ac.uz.emhare.common.security.permission.RequiresPermission;
import zw.ac.uz.emhare.finance.catalogue.*;
import zw.ac.uz.emhare.finance.catalogue.api.model.*;
import zw.ac.uz.emhare.finance.catalogue.api.model.FinanceFeeCatalogueApiModels.*;

/**
 * @author Tinashe K
 */
@RestController
@PermissionGroup(code = "FINANCE_FEE_CATALOGUES", name = "Fee catalogues")
@RequestMapping("/api/finance/fee-catalogues")
public class FinanceFeeCatalogueController {
  private final GovernedFinanceFeeCatalogueService service;
  private final EmhareCurrentUserResolver currentUserResolver;

  public FinanceFeeCatalogueController(
      GovernedFinanceFeeCatalogueService service, EmhareCurrentUserResolver currentUserResolver) {
    this.service = service;
    this.currentUserResolver = currentUserResolver;
  }

  @RequiresPermission(
      value = "FINANCE_FEE_CATALOGUE_READ",
      name = "View fee definitions and prices")
  @GetMapping
  public CatalogueRegister register() {
    return service.register();
  }

  @RequiresPermission(
      value = "FINANCE_FEE_CATALOGUE_CREATE",
      name = "Create fee definitions",
      risk = PermissionRisk.ELEVATED)
  @PostMapping
  public CatalogueSummary create(
      Authentication authentication, @Valid @RequestBody CreateCatalogue request) {
    return service.createCatalogue(request, actor(authentication));
  }

  @RequiresPermission(
      value = "FINANCE_FEE_CATALOGUE_APPROVE",
      name = "Activate or retire fee definitions",
      risk = PermissionRisk.CRITICAL)
  @PostMapping("/{id}/{action:activate|retire}")
  public CatalogueSummary move(
      Authentication authentication,
      @PathVariable UUID id,
      @PathVariable String action,
      @Valid @RequestBody WorkflowDecision request) {
    return service.moveCatalogue(id, action, request, actor(authentication));
  }

  @RequiresPermission(
      value = "FINANCE_FEE_PRICE_CREATE",
      name = "Create fee prices",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/{catalogueId}/rules")
  public RuleSummary createRule(
      Authentication authentication,
      @PathVariable UUID catalogueId,
      @Valid @RequestBody CreateRule request) {
    return service.createRule(catalogueId, request, actor(authentication));
  }

  @RequiresPermission(
      value = "FINANCE_FEE_PRICE_RATE",
      name = "Apply exchange rates to fee prices",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/rules/{ruleId}/rate")
  public RuleSummary rate(@PathVariable UUID ruleId, @RequestParam long expectedVersion) {
    return service.applyRate(ruleId, expectedVersion);
  }

  @RequiresPermission(
      value = "FINANCE_FEE_PRICE_APPROVE",
      name = "Approve or retire fee prices",
      risk = PermissionRisk.CRITICAL)
  @PostMapping("/rules/{ruleId}/{action:approve|retire}")
  public RuleSummary moveRule(
      Authentication authentication,
      @PathVariable UUID ruleId,
      @PathVariable String action,
      @Valid @RequestBody WorkflowDecision request) {
    return service.moveRule(ruleId, action, request, actor(authentication));
  }

  private UUID actor(Authentication authentication) {
    return currentUserResolver
        .fromAuthentication(authentication)
        .orElseThrow(() -> new IllegalStateException("Authenticated user is required."))
        .auditUserId();
  }
}
