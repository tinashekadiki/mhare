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
@PermissionGroup(code = "FINANCE_FEE_CATALOGUES", name = "Fee catalogues")
@RequestMapping("/api/finance/registers")
public class FinanceFeeCatalogueRegisterController {
  private final FinanceRegisters registers;

  public FinanceFeeCatalogueRegisterController(FinanceRegisters registers) {
    this.registers = registers;
  }

  @RequiresPermission(
      value = "FINANCE_FEE_CATALOGUE_READ",
      name = "View fee definitions and prices")
  @GetMapping("/{resource:catalogues|feeLines}")
  public FinanceRegisters.Page page(
      @PathVariable String resource,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "25") int size,
      @RequestParam Map<String, String> parameters) {
    return registers.page(resource, page, size, parameters);
  }
}
