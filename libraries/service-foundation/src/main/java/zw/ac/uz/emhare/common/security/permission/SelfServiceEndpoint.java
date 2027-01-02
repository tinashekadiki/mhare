package zw.ac.uz.emhare.common.security.permission;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Requires current portal access in addition to the owning service's record checks. Admissions
 * self-service is shared by applicants and returning students.
 *
 * @author Tinashe K
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@org.springframework.security.access.prepost.PreAuthorize(
    "@portalAccessGuard.permits(authentication, '{value}')")
public @interface SelfServiceEndpoint {
  String value() default "ADMISSIONS";
}
