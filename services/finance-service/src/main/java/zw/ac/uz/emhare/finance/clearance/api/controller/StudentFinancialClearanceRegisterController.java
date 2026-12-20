package zw.ac.uz.emhare.finance.clearance.api.controller;

import java.util.Map;
import org.springframework.web.bind.annotation.*;
import zw.ac.uz.emhare.common.security.permission.PermissionGroup;
import zw.ac.uz.emhare.common.security.permission.RequiresPermission;
import zw.ac.uz.emhare.finance.FinanceRegisters;

/**
 * @author Tinashe K
 */
@RestController
@PermissionGroup(code = "FINANCE_CLEARANCE_POLICIES", name = "Clearance policies")
@RequestMapping("/api/finance/registers")
public class StudentFinancialClearanceRegisterController {
  private final FinanceRegisters registers;

  public StudentFinancialClearanceRegisterController(FinanceRegisters registers) {
    this.registers = registers;
  }

  @RequiresPermission(value = "FINANCE_CLEARANCE_POLICY_READ", name = "Read clearance policies")
  @GetMapping("/{resource:clearancePolicies}")
  public FinanceRegisters.Page page(
      @PathVariable String resource,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "25") int size,
      @RequestParam Map<String, String> parameters) {
    return registers.page(resource, page, size, parameters);
  }
}
