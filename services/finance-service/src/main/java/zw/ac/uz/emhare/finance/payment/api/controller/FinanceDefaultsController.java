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
}
