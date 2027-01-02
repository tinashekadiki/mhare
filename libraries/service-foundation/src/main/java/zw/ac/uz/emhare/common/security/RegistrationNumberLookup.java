package zw.ac.uz.emhare.common.security;

import java.lang.annotation.*;

/**
 * Marks searches that can resolve a permanent registration number or its Finance alias.
 *
 * @author Tinashe K
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface RegistrationNumberLookup {
  boolean verification() default false;

  /** Limit only these resource names on a shared register route. */
  String[] resources() default {};
}
