package zw.ac.uz.emhare.common.security.permission;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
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

  @Test
  void manifestTagsEachPermissionWithEveryControllerGroupThatUsesIt() throws Exception {
    Map<String, PermissionManifest.Permission> permissions = new LinkedHashMap<>();
    for (Class<?> controller : List.of(Annotated.class, SharedReader.class)) {
      PermissionManifest.Group group = PermissionManifestScanner.group(controller);
      for (Method method : controller.getDeclaredMethods()) {
        PermissionManifestScanner.collect(method, group, permissions);
      }
    }

    PermissionManifest.Group structures =
        new PermissionManifest.Group("FINANCE_FEE_STRUCTURES", "Fee structures");
    PermissionManifest.Group reports =
        new PermissionManifest.Group("FINANCE_REPORTS", "Finance reports");
    assertThat(permissions.get("FINANCE_FEE_STRUCTURE_READ").groups())
        .containsExactly(structures, reports);
    assertThat(permissions.get("FINANCE_FEE_STRUCTURE_CREATE").groups())
        .containsExactly(structures);
    assertThat(permissions.get("FINANCE_FEE_STRUCTURE_READ").name())
        .isEqualTo("View fee structures");
  }

  @Test
  void groupCoverageRequiresAWellFormedGroupOnAssignableControllers() {
    Map<String, String> names = new HashMap<>();
    assertThat(PermissionCoverageInspector.groupViolations(Annotated.class, "FINANCE", names))
        .isEmpty();
    assertThat(PermissionCoverageInspector.groupViolations(Ungrouped.class, "FINANCE", names))
        .containsExactly(
            "Ungrouped: add @PermissionGroup so its permissions can be assigned together.");
    assertThat(PermissionCoverageInspector.groupViolations(PublicOnly.class, "FINANCE", names))
        .isEmpty();
    assertThat(PermissionCoverageInspector.groupViolations(ForeignGroup.class, "FINANCE", names))
        .containsExactly(
            "ForeignGroup: @PermissionGroup code ADMISSIONS_THINGS must start with FINANCE_.");
    assertThat(PermissionCoverageInspector.groupViolations(Renamed.class, "FINANCE", names))
        .containsExactly(
            "Renamed: @PermissionGroup FINANCE_FEE_STRUCTURES is named \"Fee structures\" elsewhere.");
  }

  @Test
  void reusesAnExistingPermissionWithoutRedefiningItsManifestOrAssignability() throws Exception {
    Map<String, PermissionManifest.Permission> permissions = new LinkedHashMap<>();
    PermissionManifestScanner.collect(
        ReusedPermission.class.getDeclaredMethod("details"), permissions);
    assertThat(permissions).isEmpty();
    PermissionManifestScanner.collect(
        Annotated.class.getDeclaredMethod("recommend"),
        PermissionManifestScanner.group(Annotated.class),
        permissions);
    assertThat(permissions.get("ADMISSIONS_UNIT_RECOMMEND").allowedScopeTypes())
        .containsExactly("ACADEMIC_UNIT");
    assertThat(
            PermissionCoverageInspector.groupViolations(
                ReusedPermission.class, "FINANCE", new HashMap<>()))
        .isEmpty();
    assertThat(PermissionCoverageInspector.violations(ReusedPermission.class))
        .containsExactly(
            "ReusedPermission.unsecured: add @PreAuthorize to enforce the existing permissions.");
  }

  @RestController
  static class ReusedPermission {
    @GetMapping("/structures/details")
    @DeclaresPermissions(existingOnly = true, value = "ADMISSIONS_UNIT_RECOMMEND")
    @PreAuthorize("hasAuthority('PERM_ADMISSIONS_UNIT_RECOMMEND')")
    void details() {}

    @GetMapping("/structures/unsecured")
    @DeclaresPermissions(existingOnly = true, value = "ADMISSIONS_UNIT_RECOMMEND")
    void unsecured() {}
  }

  @RestController
  @PermissionGroup(code = "FINANCE_FEE_STRUCTURES", name = "Fee structures")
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
  @PermissionGroup(code = "FINANCE_REPORTS", name = "Finance reports")
  static class SharedReader {
    @GetMapping("/reports/structures")
    @RequiresPermission(value = "FINANCE_FEE_STRUCTURE_READ", name = "View fee structures")
    void structures() {}
  }

  @RestController
  static class Ungrouped {
    @GetMapping("/ungrouped")
    @RequiresPermission(value = "FINANCE_THING_READ", name = "View things")
    void list() {}
  }

  @RestController
  static class PublicOnly {
    @GetMapping("/open")
    @PublicEndpoint("Published content")
    void open() {}
  }

  @RestController
  @PermissionGroup(code = "ADMISSIONS_THINGS", name = "Things")
  static class ForeignGroup {
    @GetMapping("/foreign")
    @RequiresPermission(value = "FINANCE_THING_READ", name = "View things")
    void list() {}
  }

  @RestController
  @PermissionGroup(code = "FINANCE_FEE_STRUCTURES", name = "Structures")
  static class Renamed {
    @GetMapping("/renamed")
    @RequiresPermission(value = "FINANCE_FEE_STRUCTURE_READ", name = "View fee structures")
    void list() {}
  }

  @RestController
  @PreAuthorize("hasRole('finance-officer')")
  static class Undecided {
    @GetMapping("/forgotten")
    void forgotten() {}
  }
}
