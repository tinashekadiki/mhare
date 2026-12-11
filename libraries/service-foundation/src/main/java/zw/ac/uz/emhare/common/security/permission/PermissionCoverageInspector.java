package zw.ac.uz.emhare.common.security.permission;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.util.ClassUtils;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Finds controller methods that make no explicit permission decision, and controllers whose
 * assignable permissions have no {@link PermissionGroup}. Each service's tests call {@link
 * #violations(String, String)} and expect an empty list, so a new endpoint cannot ship without an
 * assignable permission (or a recorded reason why it needs none) and a group to assign it from.
 *
 * @author Tinashe K
 */
public final class PermissionCoverageInspector {

  private PermissionCoverageInspector() {}

  private static final Pattern GROUP_CODE = Pattern.compile("[A-Z][A-Z0-9]*(_[A-Z0-9]+)*");

  /** Human-readable problems for every {@code @RestController} under the base package. */
  public static List<String> violations(String basePackage) {
    return violations(basePackage, null);
  }

  /**
   * Human-readable problems for every {@code @RestController} under the base package; group codes
   * must also start with {@code groupCodePrefix + "_"} (the service's permission code prefix, for
   * example {@code FINANCE} or {@code ACADEMIC}) when one is given.
   */
  public static List<String> violations(String basePackage, String groupCodePrefix) {
    ClassPathScanningCandidateComponentProvider scanner =
        new ClassPathScanningCandidateComponentProvider(false);
    scanner.addIncludeFilter(new AnnotationTypeFilter(RestController.class));
    List<String> violations = new ArrayList<>();
    Map<String, String> groupNames = new HashMap<>();
    for (BeanDefinition candidate : scanner.findCandidateComponents(basePackage)) {
      Class<?> controller =
          ClassUtils.resolveClassName(
              candidate.getBeanClassName(), PermissionCoverageInspector.class.getClassLoader());
      violations.addAll(violations(controller));
      violations.addAll(groupViolations(controller, groupCodePrefix, groupNames));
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
      DeclaresPermissions declared =
          AnnotatedElementUtils.findMergedAnnotation(method, DeclaresPermissions.class);
      if (declared != null
          && declared.existingOnly()
          && !AnnotatedElementUtils.hasAnnotation(method, PreAuthorize.class)) {
        violations.add(
            controller.getSimpleName()
                + "."
                + method.getName()
                + ": add @PreAuthorize to enforce the existing permissions.");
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

  /**
   * A controller with an assignable permission needs a well-formed group, and one group code keeps
   * one name across the controllers that share it.
   */
  static List<String> groupViolations(
      Class<?> controller, String groupCodePrefix, Map<String, String> groupNames) {
    List<String> violations = new ArrayList<>();
    PermissionGroup group =
        AnnotatedElementUtils.findMergedAnnotation(controller, PermissionGroup.class);
    if (group == null) {
      if (hasAssignablePermission(controller)) {
        violations.add(
            controller.getSimpleName()
                + ": add @PermissionGroup so its permissions can be assigned together.");
      }
      return violations;
    }
    String code = group.code() == null ? "" : group.code().trim();
    if (!GROUP_CODE.matcher(code).matches()) {
      violations.add(
          controller.getSimpleName()
              + ": @PermissionGroup code \""
              + code
              + "\" must be upper case words joined by underscores.");
    } else if (groupCodePrefix != null && !code.startsWith(groupCodePrefix + "_")) {
      violations.add(
          controller.getSimpleName()
              + ": @PermissionGroup code "
              + code
              + " must start with "
              + groupCodePrefix
              + "_.");
    }
    if (group.name() == null || group.name().isBlank()) {
      violations.add(controller.getSimpleName() + ": @PermissionGroup needs a name.");
    } else {
      String known = groupNames.putIfAbsent(code, group.name().trim());
      if (known != null && !known.equals(group.name().trim())) {
        violations.add(
            controller.getSimpleName()
                + ": @PermissionGroup "
                + code
                + " is named \""
                + known
                + "\" elsewhere.");
      }
    }
    return violations;
  }

  private static boolean hasAssignablePermission(Class<?> controller) {
    for (Method method : controller.getDeclaredMethods()) {
      if (AnnotatedElementUtils.hasAnnotation(method, RequestMapping.class)
          && (AnnotatedElementUtils.hasAnnotation(method, RequiresPermission.class)
              || AnnotatedElementUtils.hasAnnotation(method, ScopedPermission.class)
              || declaresAssignablePermissions(method))) {
        return true;
      }
    }
    return false;
  }

  private static boolean declaresAssignablePermissions(Method method) {
    DeclaresPermissions declared =
        AnnotatedElementUtils.findMergedAnnotation(method, DeclaresPermissions.class);
    return declared != null && !declared.existingOnly();
  }

  private static boolean decided(Method method) {
    return AnnotatedElementUtils.hasAnnotation(method, RequiresPermission.class)
        || AnnotatedElementUtils.hasAnnotation(method, ScopedPermission.class)
        || AnnotatedElementUtils.hasAnnotation(method, DeclaresPermissions.class)
        || AnnotatedElementUtils.hasAnnotation(method, SelfServiceEndpoint.class)
        || AnnotatedElementUtils.hasAnnotation(method, PublicEndpoint.class);
  }
}
