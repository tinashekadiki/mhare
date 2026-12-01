package zw.ac.uz.emhare.common.security.permission;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Declares an assignable permission that is granted for a specific scope, such as one academic
 * unit. Unlike {@link RequiresPermission} it does not authorize on its own: the method keeps its
 * own {@code @PreAuthorize} that checks the bound scope with Core. The declaration publishes the
 * permission in the service manifest so administrators can assign it.
 *
 * @author Tinashe K
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface ScopedPermission {

  String value();

  String name();

  String description() default "";

  PermissionRisk risk() default PermissionRisk.STANDARD;

  /** Scope types the permission may be bound to, for example {@code ACADEMIC_UNIT}. */
  String[] scopes() default {"ACADEMIC_UNIT"};
}
