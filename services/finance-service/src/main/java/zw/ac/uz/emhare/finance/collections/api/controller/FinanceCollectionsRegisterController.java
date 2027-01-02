package zw.ac.uz.emhare.finance.collections.api.controller;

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
@PermissionGroup(code = "FINANCE_COLLECTIONS", name = "Collections")
@RequestMapping("/api/finance/registers")
public class FinanceCollectionsRegisterController {
  private final FinanceRegisters registers;

  public FinanceCollectionsRegisterController(FinanceRegisters registers) {
    this.registers = registers;
  }

  @RequiresPermission(value = "FINANCE_COLLECTIONS_READ", name = "View collections")
  @GetMapping("/{resource:payments|exchangeRates|allocations|creditNotes}")
  @RegistrationNumberLookup(resources = {"payments"})
  public FinanceRegisters.Page page(
      @PathVariable String resource,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "25") int size,
      @RequestParam Map<String, String> parameters) {
    return registers.page(resource, page, size, parameters);
  }
}
