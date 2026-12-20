package zw.ac.uz.emhare.finance.catalogue.api.controller;

import java.util.Map;
import org.springframework.web.bind.annotation.*;
import zw.ac.uz.emhare.common.security.permission.PermissionGroup;
import zw.ac.uz.emhare.common.security.permission.RequiresPermission;
import zw.ac.uz.emhare.finance.FinanceRegisters;

/**
 * @author Tinashe K
 */
@RestController
@PermissionGroup(code = "FINANCE_FEE_STRUCTURES", name = "Fee structures")
@RequestMapping("/api/finance/registers")
public class FinanceFeeStructureRegisterController {
  private final FinanceRegisters registers;

  public FinanceFeeStructureRegisterController(FinanceRegisters registers) {
    this.registers = registers;
  }

  @RequiresPermission(value = "FINANCE_FEE_STRUCTURE_READ", name = "View fee structures")
  @GetMapping("/{resource:structures|structureLines}")
  public FinanceRegisters.Page page(
      @PathVariable String resource,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "25") int size,
      @RequestParam Map<String, String> parameters) {
    return registers.page(resource, page, size, parameters);
  }
}
