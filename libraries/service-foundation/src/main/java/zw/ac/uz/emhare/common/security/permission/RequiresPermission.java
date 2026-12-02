package zw.ac.uz.emhare.common.security.permission;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.security.access.prepost.PreAuthorize;

/**
 * The assignable permission a controller method requires. The method is allowed only when the
 * caller's effective permissions include {@link #value()}.
 *
 * <p>Every annotated method is published in its service's permission manifest at startup, so the
 * permission appears in Core's catalogue and can be added to roles without a code change. Codes
 * follow {@code <SERVICE>_<RESOURCE>_<ACTION>}, for example {@code FINANCE_FEE_STRUCTURE_CREATE}.
 *
 * @author Tinashe K
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@PreAuthorize("hasAuthority('" + EmharePermissionAuthorities.PREFIX + "{value}')")
public @interface RequiresPermission {

  /** Stable permission code, for example {@code FINANCE_FEE_STRUCTURE_CREATE}. */
  String value();

  /** Short administrator-facing name, for example "Create fee structures". */
  String name();

  /** What the permission allows; defaults to {@link #name()} when blank. */
  String description() default "";

  PermissionRisk risk() default PermissionRisk.STANDARD;

  /**
   * Scope types the permission may be granted at. Faculty-level grants still count here; the
   * service limits what such a caller sees (for example to their own faculty's applications).
   */
  String[] scopes() default {"INSTITUTION"};
}
