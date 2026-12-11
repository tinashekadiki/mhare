package zw.ac.uz.emhare.common.security.permission;

import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;
import org.springframework.util.ClassUtils;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

/**
 * Builds this service's permission manifest from its controller methods, so a new {@link
 * RequiresPermission} becomes assignable as soon as the service runs.
 *
 * @author Tinashe K
 */
@Component
public class PermissionManifestScanner {

  private final ObjectProvider<RequestMappingHandlerMapping> handlerMappings;
  private final String serviceCode;
  private final boolean complete;
  private final List<String> codePrefixes;
  private volatile PermissionManifest manifest;

  public PermissionManifestScanner(
      ObjectProvider<RequestMappingHandlerMapping> handlerMappings, Environment environment) {
    this.handlerMappings = handlerMappings;
    this.serviceCode = serviceCode(environment);
    this.complete =
        environment.getProperty("emhare.permissions.manifest-complete", Boolean.class, false);
    this.codePrefixes = codePrefixes(environment, serviceCode);
  }

  /** The manifest of every permission this service's controllers enforce. */
  public PermissionManifest manifest() {
    PermissionManifest current = manifest;
    if (current == null) {
      current = scan();
      manifest = current;
    }
    return current;
  }

  private PermissionManifest scan() {
    Map<String, PermissionManifest.Permission> permissions = new LinkedHashMap<>();
    handlerMappings
        .orderedStream()
        .flatMap(mapping -> mapping.getHandlerMethods().values().stream())
        .sorted(
            Comparator.comparing((HandlerMethod handler) -> handler.getMethod().toGenericString()))
        .forEach(
            handler -> collect(handler.getMethod(), group(handler.getBeanType()), permissions));
    // A service publishes only the permissions it owns; Core rejects codes owned by others.
    permissions.keySet().removeIf(code -> codePrefixes.stream().noneMatch(code::startsWith));
    List<PermissionManifest.Permission> sorted = new ArrayList<>(permissions.values());
    sorted.sort(Comparator.comparing(PermissionManifest.Permission::code));
    return new PermissionManifest(serviceCode, version(sorted), complete, List.copyOf(sorted));
  }

  /** The controller's {@link PermissionGroup}, or null when it has none. */
  static PermissionManifest.Group group(Class<?> controller) {
    PermissionGroup group =
        AnnotatedElementUtils.findMergedAnnotation(
            ClassUtils.getUserClass(controller), PermissionGroup.class);
    return group == null ? null : new PermissionManifest.Group(group.code(), group.name());
  }

  static void collect(Method method, Map<String, PermissionManifest.Permission> permissions) {
    collect(method, null, permissions);
  }

  /** Adds the method's permissions, each tagged with the controller's group. */
  static void collect(
      Method method,
      PermissionManifest.Group group,
      Map<String, PermissionManifest.Permission> permissions) {
    Map<String, PermissionManifest.Permission> declared = new LinkedHashMap<>();
    declared(method, declared);
    declared.forEach(
        (code, permission) -> {
          PermissionManifest.Permission known = permissions.putIfAbsent(code, permission);
          PermissionManifest.Permission current = known == null ? permission : known;
          permissions.put(code, withGroup(current, group));
        });
  }

  private static PermissionManifest.Permission withGroup(
      PermissionManifest.Permission permission, PermissionManifest.Group group) {
    if (group == null || permission.groups().contains(group)) {
      return permission;
    }
    List<PermissionManifest.Group> groups = new ArrayList<>(permission.groups());
    groups.add(group);
    groups.sort(Comparator.comparing(PermissionManifest.Group::code));
    return new PermissionManifest.Permission(
        permission.code(),
        permission.name(),
        permission.description(),
        permission.riskLevel(),
        permission.allowedScopeTypes(),
        groups);
  }

  private static void declared(
      Method method, Map<String, PermissionManifest.Permission> permissions) {
    RequiresPermission required =
        AnnotatedElementUtils.findMergedAnnotation(method, RequiresPermission.class);
    if (required != null) {
      permissions.putIfAbsent(
          required.value(),
          new PermissionManifest.Permission(
              required.value(),
              required.name(),
              describe(required.description(), required.name()),
              required.risk().name(),
              Set.of(required.scopes())));
    }
    DeclaresPermissions declared =
        AnnotatedElementUtils.findMergedAnnotation(method, DeclaresPermissions.class);
    if (declared != null && !declared.existingOnly()) {
      for (String code : declared.value()) {
        permissions.putIfAbsent(
            code,
            new PermissionManifest.Permission(
                code, humanize(code), humanize(code), "STANDARD", Set.of("INSTITUTION")));
      }
    }
    ScopedPermission scoped =
        AnnotatedElementUtils.findMergedAnnotation(method, ScopedPermission.class);
    if (scoped != null) {
      permissions.putIfAbsent(
          scoped.value(),
          new PermissionManifest.Permission(
              scoped.value(),
              scoped.name(),
              describe(scoped.description(), scoped.name()),
              scoped.risk().name(),
              Set.of(scoped.scopes())));
    }
  }

  private static String describe(String description, String name) {
    return description == null || description.isBlank() ? name : description;
  }

  /** A content hash, so Core can tell when a service's permissions changed. */
  private static String version(List<PermissionManifest.Permission> permissions) {
    try {
      MessageDigest digest = MessageDigest.getInstance("SHA-256");
      for (PermissionManifest.Permission permission : permissions) {
        digest.update(
            (permission.code() + "|" + permission.name() + "|" + permission.riskLevel())
                .getBytes(StandardCharsets.UTF_8));
        for (PermissionManifest.Group group : permission.groups()) {
          digest.update(("|" + group.code() + "=" + group.name()).getBytes(StandardCharsets.UTF_8));
        }
        digest.update("\n".getBytes(StandardCharsets.UTF_8));
      }
      return "scan-" + HexFormat.of().formatHex(digest.digest()).substring(0, 16);
    } catch (NoSuchAlgorithmException exception) {
      throw new IllegalStateException("SHA-256 is unavailable.", exception);
    }
  }

  /**
   * "FINANCE_FEE_STRUCTURE_READ" → "Finance fee structure read", for codes declared without a name.
   */
  static String humanize(String code) {
    String words = code.toLowerCase(Locale.ROOT).replace('_', ' ');
    return Character.toUpperCase(words.charAt(0)) + words.substring(1);
  }

  /** {@code emhare.permissions.code-prefixes}, or the service code followed by "_". */
  static List<String> codePrefixes(Environment environment, String serviceCode) {
    String configured = environment.getProperty("emhare.permissions.code-prefixes");
    if (configured == null || configured.isBlank()) {
      return List.of(serviceCode + "_");
    }
    return java.util.Arrays.stream(configured.split(","))
        .map(String::trim)
        .filter(prefix -> !prefix.isEmpty())
        .toList();
  }

  /** {@code emhare.permissions.service-code}, or the application name without "-service". */
  static String serviceCode(Environment environment) {
    String configured = environment.getProperty("emhare.permissions.service-code");
    if (configured != null && !configured.isBlank()) {
      return configured.trim().toUpperCase(Locale.ROOT);
    }
    String applicationName = environment.getProperty("spring.application.name", "unknown");
    return applicationName.replaceFirst("-service$", "").replace('-', '_').toUpperCase(Locale.ROOT);
  }
}
