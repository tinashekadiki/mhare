package zw.ac.uz.emhare.common.security.permission;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * @author Tinashe K
 */
class PermissionManifestAndCoverageTest {

  @Test
  void manifestCollectsEachPermissionOnceWithItsScope() throws Exception {
    Map<String, PermissionManifest.Permission> permissions = new LinkedHashMap<>();
    for (Method method : Annotated.class.getDeclaredMethods()) {
      PermissionManifestScanner.collect(method, permissions);
    }

    assertThat(permissions.keySet())
        .containsExactlyInAnyOrder(
            "FINANCE_FEE_STRUCTURE_READ",
            "FINANCE_FEE_STRUCTURE_CREATE",
            "ADMISSIONS_UNIT_RECOMMEND");
    assertThat(permissions.get("FINANCE_FEE_STRUCTURE_READ").description())
        .isEqualTo("View fee structures");
    assertThat(permissions.get("FINANCE_FEE_STRUCTURE_CREATE").riskLevel()).isEqualTo("ELEVATED");
    assertThat(permissions.get("ADMISSIONS_UNIT_RECOMMEND").allowedScopeTypes())
        .isEqualTo(Set.of("ACADEMIC_UNIT"));
  }

  @Test
  void serviceCodeComesFromTheApplicationNameUnlessConfigured() {
    assertThat(
            PermissionManifestScanner.serviceCode(
                new MockEnvironment().withProperty("spring.application.name", "finance-service")))
        .isEqualTo("FINANCE");
    assertThat(
            PermissionManifestScanner.serviceCode(
                new MockEnvironment()
                    .withProperty("spring.application.name", "core-identity-service")
                    .withProperty("emhare.permissions.service-code", "core")))
        .isEqualTo("CORE");
  }

  @Test
  void coverageAcceptsDecidedMethodsAndFlagsTheRest() {
    assertThat(PermissionCoverageInspector.violations(Annotated.class)).isEmpty();
    assertThat(PermissionCoverageInspector.violations(Undecided.class))
        .containsExactlyInAnyOrder(
            "Undecided: move the class-level @PreAuthorize onto each method.",
            "Undecided.forgotten: add @RequiresPermission, @ScopedPermission, @DeclaresPermissions,"
                + " @SelfServiceEndpoint, or @PublicEndpoint.");
  }

  @RestController
  static class Annotated {
    @GetMapping("/structures")
    @RequiresPermission(value = "FINANCE_FEE_STRUCTURE_READ", name = "View fee structures")
    void list() {}

    @GetMapping("/structures/{id}")
    @RequiresPermission(value = "FINANCE_FEE_STRUCTURE_READ", name = "View fee structures")
    void get() {}

    @PostMapping("/structures")
    @RequiresPermission(
        value = "FINANCE_FEE_STRUCTURE_CREATE",
        name = "Create fee structures",
        risk = PermissionRisk.ELEVATED)
    void create() {}

    @PostMapping("/recommendations")
    @ScopedPermission(value = "ADMISSIONS_UNIT_RECOMMEND", name = "Recommend for a unit")
    @PreAuthorize("@admissionsRbac.has(authentication, 'ADMISSIONS_UNIT_RECOMMEND')")
    void recommend() {}

    @GetMapping("/me")
    @SelfServiceEndpoint
    void mine() {}

    @GetMapping("/public")
    @PublicEndpoint("Published content")
    void published() {}

    void notAnEndpoint() {}
  }

  @RestController
  @PreAuthorize("hasRole('finance-officer')")
  static class Undecided {
    @GetMapping("/forgotten")
    void forgotten() {}
  }
}
