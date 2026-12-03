package zw.ac.uz.emhare.common.security.permission;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Groups a controller's assignable permissions so an administrator can grant them together. The
 * group is a label for "Roles and access", not an authorization decision, so it belongs on the
 * class; each method still declares its own permission.
 *
 * <p>Every permission a controller's methods use is published under the controller's group. A
 * permission shared by several controllers appears under each of their groups. Controllers that
 * serve the same resource may share a group by using the same code and name.
 *
 * @author Tinashe K
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface PermissionGroup {

  /**
   * Stable group code starting with the service code, for example {@code FINANCE_FEE_STRUCTURES}.
   */
  String code();

  /** Short administrator-facing name, for example "Fee structures". */
  String name();
}
