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
import zw.ac.uz.emhare.common.security.permission.RequiresPermission;
import zw.ac.uz.emhare.finance.catalogue.*;
import zw.ac.uz.emhare.finance.catalogue.api.model.*;
import zw.ac.uz.emhare.finance.catalogue.api.model.FinanceStudentDiscountApiModels.CreateDiscount;
import zw.ac.uz.emhare.finance.catalogue.api.model.FinanceStudentDiscountApiModels.DiscountDecision;
import zw.ac.uz.emhare.finance.catalogue.api.model.FinanceStudentDiscountApiModels.DiscountRegister;
import zw.ac.uz.emhare.finance.catalogue.api.model.FinanceStudentDiscountApiModels.DiscountSummary;

/**
 * @author Tinashe K
 */
@RestController
@PermissionGroup(code = "FINANCE_STUDENT_DISCOUNTS", name = "Student discounts")
@RequestMapping("/api/finance/student-discounts")
public class FinanceStudentDiscountController {
  private final GovernedFinanceStudentDiscountService service;
  private final EmhareCurrentUserResolver currentUserResolver;

  public FinanceStudentDiscountController(
      GovernedFinanceStudentDiscountService service,
      EmhareCurrentUserResolver currentUserResolver) {
    this.service = service;
    this.currentUserResolver = currentUserResolver;
  }

  @RequiresPermission(value = "FINANCE_STUDENT_DISCOUNT_READ", name = "View student discounts")
  @GetMapping
  public DiscountRegister register() {
    return service.register();
  }

  @RequiresPermission(
      value = "FINANCE_STUDENT_DISCOUNT_CREATE",
      name = "Create student discounts",
      risk = PermissionRisk.ELEVATED)
  @PostMapping
  public DiscountSummary create(
      Authentication authentication, @Valid @RequestBody CreateDiscount request) {
    return service.create(request, actor(authentication));
  }

  @RequiresPermission(
      value = "FINANCE_STUDENT_DISCOUNT_APPROVE",
      name = "Activate or retire student discounts",
      risk = PermissionRisk.CRITICAL)
  @PostMapping("/{discountId}/{action:activate|retire}")
  public DiscountSummary move(
      Authentication authentication,
      @PathVariable("discountId") UUID discountId,
      @PathVariable("action") String action,
      @Valid @RequestBody DiscountDecision request) {
    return service.move(discountId, action, request, actor(authentication));
  }

  private UUID actor(Authentication authentication) {
    return currentUserResolver
        .fromAuthentication(authentication)
        .orElseThrow(() -> new IllegalStateException("Authenticated user is required."))
        .auditUserId();
  }
}
