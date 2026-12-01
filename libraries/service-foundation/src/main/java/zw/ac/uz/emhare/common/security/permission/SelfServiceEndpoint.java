package zw.ac.uz.emhare.common.security.permission;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a controller method where applicants or students act on their own record. Such methods are
 * authorized by identity (the caller must own the record), not by an assignable staff permission.
 * The method keeps its own security rule; this marker records the decision for the permission
 * coverage check.
 *
 * @author Tinashe K
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface SelfServiceEndpoint {}
