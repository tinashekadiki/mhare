package zw.ac.uz.emhare.common.security.permission;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Records the assignable permissions a method's own rule combines, for rules a single {@link
 * RequiresPermission} cannot express, such as "review OR recommend". The method keeps its
 * {@code @PreAuthorize} written with {@code hasAuthority('PERM_...')}. The codes are published in
 * the service manifest when they belong to the service.
 *
 * @author Tinashe K
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface DeclaresPermissions {

  /** Permission codes the rule uses. */
  String[] value();

  /**
   * References permissions defined by the existing endpoints. These uses do not add entries or
   * groups to the manifest or change the original permission's scope or risk.
   */
  boolean existingOnly() default false;
}
