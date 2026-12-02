package zw.ac.uz.emhare.common.security.permission;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a controller method that deliberately needs no assignable permission, for example public
 * content or a read any signed-in user may make. The method still carries its own security rule
 * (such as {@code @PreAuthorize("isAuthenticated()")}); this marker records the decision so the
 * permission coverage check accepts it.
 *
 * @author Tinashe K
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface PublicEndpoint {

  /** Why no assignable permission is needed. */
  String value();
}
