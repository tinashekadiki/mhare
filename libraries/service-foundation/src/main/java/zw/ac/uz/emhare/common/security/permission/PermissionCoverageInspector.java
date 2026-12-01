package zw.ac.uz.emhare.common.security.permission;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.util.ClassUtils;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Finds controller methods that make no explicit permission decision. Each service's tests call
 * {@link #violations(String)} and expect an empty list, so a new endpoint cannot ship without an
 * assignable permission (or a recorded reason why it needs none).
 *
 * @author Tinashe K
 */
public final class PermissionCoverageInspector {

  private PermissionCoverageInspector() {}

  /** Human-readable problems for every {@code @RestController} under the base package. */
  public static List<String> violations(String basePackage) {
    ClassPathScanningCandidateComponentProvider scanner =
        new ClassPathScanningCandidateComponentProvider(false);
    scanner.addIncludeFilter(new AnnotationTypeFilter(RestController.class));
    List<String> violations = new ArrayList<>();
    for (BeanDefinition candidate : scanner.findCandidateComponents(basePackage)) {
      Class<?> controller =
          ClassUtils.resolveClassName(
              candidate.getBeanClassName(), PermissionCoverageInspector.class.getClassLoader());
      violations.addAll(violations(controller));
    }
    violations.sort(Comparator.naturalOrder());
    return violations;
  }

  static List<String> violations(Class<?> controller) {
    List<String> violations = new ArrayList<>();
    if (AnnotatedElementUtils.hasAnnotation(controller, PreAuthorize.class)) {
      violations.add(
          controller.getSimpleName() + ": move the class-level @PreAuthorize onto each method.");
    }
    for (Method method : controller.getDeclaredMethods()) {
      if (!AnnotatedElementUtils.hasAnnotation(method, RequestMapping.class)) {
        continue;
      }
      if (!decided(method)) {
        violations.add(
            controller.getSimpleName()
                + "."
                + method.getName()
                + ": add @RequiresPermission, @ScopedPermission, @DeclaresPermissions, @SelfServiceEndpoint,"
                + " or @PublicEndpoint.");
      }
    }
    return violations;
  }

  private static boolean decided(Method method) {
    return AnnotatedElementUtils.hasAnnotation(method, RequiresPermission.class)
        || AnnotatedElementUtils.hasAnnotation(method, ScopedPermission.class)
        || AnnotatedElementUtils.hasAnnotation(method, DeclaresPermissions.class)
        || AnnotatedElementUtils.hasAnnotation(method, SelfServiceEndpoint.class)
        || AnnotatedElementUtils.hasAnnotation(method, PublicEndpoint.class);
  }
}
