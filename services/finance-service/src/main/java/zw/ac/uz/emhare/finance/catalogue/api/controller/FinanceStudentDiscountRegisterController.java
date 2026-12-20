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
@PermissionGroup(code = "FINANCE_STUDENT_DISCOUNTS", name = "Student discounts")
@RequestMapping("/api/finance/registers")
public class FinanceStudentDiscountRegisterController {
  private final FinanceRegisters registers;

  public FinanceStudentDiscountRegisterController(FinanceRegisters registers) {
    this.registers = registers;
  }

  @RequiresPermission(value = "FINANCE_STUDENT_DISCOUNT_READ", name = "View student discounts")
  @GetMapping("/{resource:discounts}")
  public FinanceRegisters.Page page(
      @PathVariable String resource,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "25") int size,
      @RequestParam Map<String, String> parameters) {
    return registers.page(resource, page, size, parameters);
  }
}
