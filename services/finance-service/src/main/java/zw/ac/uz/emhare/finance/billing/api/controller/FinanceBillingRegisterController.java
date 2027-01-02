package zw.ac.uz.emhare.finance.billing.api.controller;

import java.util.Map;
import org.springframework.web.bind.annotation.*;
import zw.ac.uz.emhare.common.security.RegistrationNumberLookup;
import zw.ac.uz.emhare.common.security.permission.PermissionGroup;
import zw.ac.uz.emhare.common.security.permission.RequiresPermission;
import zw.ac.uz.emhare.finance.FinanceRegisters;

/**
 * @author Tinashe K
 */
@RestController
@PermissionGroup(code = "FINANCE_BILLING", name = "Billing")
@RequestMapping("/api/finance/registers")
public class FinanceBillingRegisterController {
  private final FinanceRegisters registers;

  public FinanceBillingRegisterController(FinanceRegisters registers) {
    this.registers = registers;
  }

  @RequiresPermission(value = "FINANCE_BILLING_READ", name = "View billing")
  @GetMapping("/{resource:billingEvents|billingPolicies|invoices|invoiceLines}")
  @RegistrationNumberLookup(resources = {"billingEvents", "invoices"})
  public FinanceRegisters.Page page(
      @PathVariable String resource,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "25") int size,
      @RequestParam Map<String, String> parameters) {
    return registers.page(resource, page, size, parameters);
  }
}
