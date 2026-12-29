package zw.ac.uz.emhare.finance.payment.api.controller;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.Set;
import org.springframework.web.bind.annotation.*;
import zw.ac.uz.emhare.common.security.permission.PermissionGroup;
import zw.ac.uz.emhare.common.security.permission.PermissionRisk;
import zw.ac.uz.emhare.common.security.permission.RequiresPermission;
import zw.ac.uz.emhare.finance.payment.provider.ApplicationPaymentDefaultsService;
import zw.ac.uz.emhare.finance.payment.provider.ApplicationPaymentDefaultsService.Settings;

/**
 * @author Tinashe K
 */
@RestController
@PermissionGroup(code = "FINANCE_APPLICATION_PAYMENTS", name = "Application payments")
@RequestMapping("/api/finance/defaults/payment-methods")
public class FinanceDefaultsController {
  private final ApplicationPaymentDefaultsService defaults;

  public FinanceDefaultsController(ApplicationPaymentDefaultsService defaults) {
    this.defaults = defaults;
  }

  @GetMapping
  @RequiresPermission(
      value = "FINANCE_PAYMENT_DEFAULTS_MANAGE",
      name = "Manage application payment methods",
      risk = PermissionRisk.CRITICAL)
  public Settings current() {
    return defaults.current();
  }

  public record Update(@NotNull Set<@NotNull String> active, @NotNull Long version) {}

  @PutMapping
  @RequiresPermission(
      value = "FINANCE_PAYMENT_DEFAULTS_MANAGE",
      name = "Manage application payment methods",
      risk = PermissionRisk.CRITICAL)
  public Settings update(@Valid @RequestBody Update request) {
    return defaults.update(request.active(), request.version());
  }

  public record ConnectionTest(@NotNull Long version) {}

  @PostMapping("/{method}/test-connection")
  @RequiresPermission(
      value = "FINANCE_PAYMENT_DEFAULTS_MANAGE",
      name = "Manage application payment methods",
      risk = PermissionRisk.CRITICAL)
  public Settings testConnection(
      @PathVariable("method") String method, @Valid @RequestBody ConnectionTest request) {
    return defaults.testConnection(method, request.version());
  }

  public record MethodUpdate(
      @NotNull Set<@NotNull String> currencies,
      java.util.UUID logoDocumentId,
      @NotNull java.util.Map<String, String> credentials,
      java.util.Map<String, String> connection,
      @NotNull Long version) {
    @Override
    public String toString() {
      return "Payment method update";
    }
  }

  @PutMapping("/{method}")
  @RequiresPermission(
      value = "FINANCE_PAYMENT_DEFAULTS_MANAGE",
      name = "Manage application payment methods",
      risk = PermissionRisk.CRITICAL)
  public Settings configure(
      @PathVariable("method") String method, @Valid @RequestBody MethodUpdate request) {
    return defaults.updateMethod(
        method,
        request.currencies(),
        request.logoDocumentId(),
        request.credentials(),
        request.connection() == null ? java.util.Map.of() : request.connection(),
        request.version());
  }
}
