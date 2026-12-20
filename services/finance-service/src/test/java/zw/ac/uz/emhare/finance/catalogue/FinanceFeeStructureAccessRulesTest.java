package zw.ac.uz.emhare.finance.catalogue;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Method;
import java.util.Arrays;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.prepost.PreAuthorize;
import zw.ac.uz.emhare.common.security.permission.PermissionCoverageInspector;
import zw.ac.uz.emhare.common.security.permission.RequiresPermission;
import zw.ac.uz.emhare.finance.catalogue.api.controller.FinanceFeeStructureController;
import zw.ac.uz.emhare.finance.catalogue.api.controller.FinanceFeeStructureRegisterController;

/**
 * ADR-0023: every Finance endpoint declares its own assignable permission, and fee-structure
 * preparation is separate from activation so an administrator can grant one without the other.
 *
 * @author Tinashe K
 */
class FinanceFeeStructureAccessRulesTest {

  @Test
  void everyFinanceEndpointDeclaresItsPermission() {
    assertThat(PermissionCoverageInspector.violations("zw.ac.uz.emhare.finance", "FINANCE"))
        .isEmpty();
  }

  @Test
  void viewingCreatingAndActivatingFeeStructuresAreSeparatePermissions() {
    assertThat(permission(FinanceFeeStructureRegisterController.class, "page"))
        .isEqualTo("FINANCE_FEE_STRUCTURE_READ");
    assertThat(permission(FinanceFeeStructureController.class, "create"))
        .isEqualTo("FINANCE_FEE_STRUCTURE_CREATE");
    assertThat(permission(FinanceFeeStructureController.class, "move"))
        .isEqualTo("FINANCE_FEE_STRUCTURE_APPROVE");
  }

  @Test
  void noFixedRealmRoleRulesRemain() {
    assertThat(FinanceFeeStructureController.class.getAnnotation(PreAuthorize.class)).isNull();
  }

  private static String permission(Class<?> controller, String methodName) {
    Method method =
        Arrays.stream(controller.getDeclaredMethods())
            .filter(candidate -> candidate.getName().equals(methodName))
            .findFirst()
            .orElseThrow();
    return method.getAnnotation(RequiresPermission.class).value();
  }
}
