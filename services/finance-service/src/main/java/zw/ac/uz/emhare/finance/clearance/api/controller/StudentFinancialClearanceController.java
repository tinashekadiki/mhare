package zw.ac.uz.emhare.finance.clearance.api.controller;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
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
import zw.ac.uz.emhare.finance.clearance.StudentFinancialClearanceService;
import zw.ac.uz.emhare.finance.clearance.StudentFinancialClearanceService.PolicySummary;

/** Admin API for Finance-owned registration-clearance policies. @author Tinashe K */
@RestController
@PermissionGroup(code = "FINANCE_CLEARANCE_POLICIES", name = "Clearance policies")
@RequestMapping("/api/finance/registration-clearance-policies")
public class StudentFinancialClearanceController {
  private final StudentFinancialClearanceService service;
  private final EmhareCurrentUserResolver currentUsers;

  public StudentFinancialClearanceController(
      StudentFinancialClearanceService service, EmhareCurrentUserResolver currentUsers) {
    this.service = service;
    this.currentUsers = currentUsers;
  }

  @RequiresPermission(value = "FINANCE_CLEARANCE_POLICY_READ", name = "Read clearance policies")
  @GetMapping
  public List<PolicySummary> policies() {
    return service.policies();
  }

  @RequiresPermission(
      value = "FINANCE_CLEARANCE_POLICY_MANAGE",
      name = "Manage clearance policies",
      risk = PermissionRisk.ELEVATED)
  @PostMapping
  public PolicySummary create(
      Authentication authentication, @Valid @RequestBody CreatePolicy body) {
    return service.create(
        new StudentFinancialClearanceService.CreatePolicy(
            body.code(),
            body.name(),
            body.academicPeriodId(),
            body.maximumOutstandingBaseAmount(),
            body.validFrom(),
            body.validUntil()),
        actor(authentication));
  }

  @RequiresPermission(
      value = "FINANCE_CLEARANCE_POLICY_APPROVE",
      name = "Approve clearance policies",
      risk = PermissionRisk.CRITICAL)
  @PostMapping("/{id}/{action:activate|retire}")
  public PolicySummary decide(
      Authentication authentication,
      @PathVariable UUID id,
      @PathVariable String action,
      @Valid @RequestBody Decision body) {
    StudentFinancialClearanceService.Decision command =
        new StudentFinancialClearanceService.Decision(body.reason());
    return "activate".equals(action)
        ? service.activate(id, command, actor(authentication))
        : service.retire(id, command, actor(authentication));
  }

  private UUID actor(Authentication authentication) {
    return currentUsers
        .fromAuthentication(authentication)
        .orElseThrow(() -> new IllegalStateException("Authenticated user is required."))
        .auditUserId();
  }

  public record CreatePolicy(
      @NotBlank @Size(max = 50) String code,
      @NotBlank @Size(max = 180) String name,
      UUID academicPeriodId,
      @NotNull @DecimalMin("0.00") BigDecimal maximumOutstandingBaseAmount,
      @NotNull Instant validFrom,
      Instant validUntil) {}

  public record Decision(@NotBlank @Size(max = 1000) String reason) {}
}
