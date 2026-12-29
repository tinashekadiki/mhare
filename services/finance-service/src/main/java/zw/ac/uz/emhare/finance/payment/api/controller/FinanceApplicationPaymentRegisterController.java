package zw.ac.uz.emhare.finance.payment.api.controller;

import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import zw.ac.uz.emhare.common.security.permission.PermissionGroup;
import zw.ac.uz.emhare.common.security.permission.RequiresPermission;
import zw.ac.uz.emhare.finance.FinanceRegisters;

/**
 * @author Tinashe K
 */
@RestController
@PermissionGroup(code = "FINANCE_APPLICATION_PAYMENTS", name = "Application payments")
public class FinanceApplicationPaymentRegisterController {
  private final FinanceRegisters registers;

  public FinanceApplicationPaymentRegisterController(FinanceRegisters registers) {
    this.registers = registers;
  }

  @RequiresPermission(
      value = "FINANCE_APPLICATION_PAYMENT_READ",
      name = "View applicant payment references")
  @GetMapping("/api/finance/registers/applicationPayments")
  public FinanceRegisters.Page page(
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "25") int size,
      @RequestParam Map<String, String> parameters) {
    return registers.page("applicationPayments", page, size, parameters);
  }
}
