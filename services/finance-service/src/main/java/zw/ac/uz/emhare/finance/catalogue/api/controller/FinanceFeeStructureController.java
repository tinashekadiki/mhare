package zw.ac.uz.emhare.finance.catalogue.api.controller;

import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import zw.ac.uz.emhare.common.security.EmhareCurrentUserResolver;
import zw.ac.uz.emhare.common.security.permission.PermissionGroup;
import zw.ac.uz.emhare.common.security.permission.PermissionRisk;
import zw.ac.uz.emhare.common.security.permission.PublicEndpoint;
import zw.ac.uz.emhare.common.security.permission.RequiresPermission;
import zw.ac.uz.emhare.finance.catalogue.*;
import zw.ac.uz.emhare.finance.catalogue.api.model.*;
import zw.ac.uz.emhare.finance.catalogue.api.model.FinanceFeeStructureApiModels.ApplicationFeePricing;
import zw.ac.uz.emhare.finance.catalogue.api.model.FinanceFeeStructureApiModels.CreateStructure;
import zw.ac.uz.emhare.finance.catalogue.api.model.FinanceFeeStructureApiModels.ResolveStructure;
import zw.ac.uz.emhare.finance.catalogue.api.model.FinanceFeeStructureApiModels.StructureDecision;
import zw.ac.uz.emhare.finance.catalogue.api.model.FinanceFeeStructureApiModels.StructureSummary;

/**
 * @author Tinashe K
 */
@RestController
@PermissionGroup(code = "FINANCE_FEE_STRUCTURES", name = "Fee structures")
@RequestMapping("/api/finance/fee-structures")
public class FinanceFeeStructureController {
  private final GovernedFinanceFeeStructureService service;
  private final zw.ac.uz.emhare.finance.FinanceRegisters registers;
  private final EmhareCurrentUserResolver currentUserResolver;

  public FinanceFeeStructureController(
      GovernedFinanceFeeStructureService service,
      EmhareCurrentUserResolver currentUserResolver,
      zw.ac.uz.emhare.finance.FinanceRegisters registers) {
    this.registers = registers;
    this.service = service;
    this.currentUserResolver = currentUserResolver;
  }

  // Method rules replace the class rule. Viewing and preparing structures can be granted to other
  // roles; activating and retiring stay with Finance roles (maker-checker).

  /**
   * Application fee options for Admissions to link to application types; any signed-in user may
   * read.
   */
  @PublicEndpoint("Admissions links application fees; lists codes, names and amounts only.")
  @GetMapping("/application-options")
  public zw.ac.uz.emhare.finance.FinanceRegisters.Page applicationOptions(
      @org.springframework.web.bind.annotation.RequestParam(defaultValue = "0") int page,
      @org.springframework.web.bind.annotation.RequestParam(defaultValue = "25") int size,
      @org.springframework.web.bind.annotation.RequestParam
          java.util.Map<String, String> parameters) {
    return registers.page("applicationOptions", page, size, parameters);
  }

  @PublicEndpoint("Applicants and staff see the price of a fee structure they are offered.")
  @GetMapping("/{structureId}/pricing")
  public ApplicationFeePricing pricing(@PathVariable UUID structureId) {
    return service.pricing(structureId);
  }

  @RequiresPermission(
      value = "FINANCE_FEE_STRUCTURE_CREATE",
      name = "Create fee structures",
      risk = PermissionRisk.ELEVATED)
  @PostMapping
  public StructureSummary create(
      Authentication authentication, @Valid @RequestBody CreateStructure request) {
    return service.create(request, actor(authentication));
  }

  @RequiresPermission(
      value = "FINANCE_FEE_STRUCTURE_APPROVE",
      name = "Activate or retire fee structures",
      risk = PermissionRisk.CRITICAL)
  @PostMapping("/{structureId}/{action:activate|retire}")
  public StructureSummary move(
      Authentication authentication,
      @PathVariable("structureId") UUID structureId,
      @PathVariable("action") String action,
      @Valid @RequestBody StructureDecision request) {
    return service.move(structureId, action, request, actor(authentication));
  }

  @PublicEndpoint(
      "Admissions resolves the governed price for an application on the caller's behalf.")
  @PostMapping("/resolve")
  public StructureSummary resolve(@Valid @RequestBody ResolveStructure request) {
    return service.resolve(request);
  }

  private UUID actor(Authentication authentication) {
    return currentUserResolver
        .fromAuthentication(authentication)
        .orElseThrow(() -> new IllegalStateException("Authenticated user is required."))
        .auditUserId();
  }
}
