package zw.ac.uz.emhare.common.security.permission;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.authorization.AuthorizationDeniedException;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.core.annotation.AnnotationTemplateExpressionDefaults;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

/**
 * Proves {@code @RequiresPermission("X")} enforces {@code PERM_X} through Spring's templated
 * {@code @PreAuthorize}.
 *
 * @author Tinashe K
 */
@SpringJUnitConfig(RequiresPermissionEnforcementTest.Config.class)
class RequiresPermissionEnforcementTest {

  @Autowired FeeStructures feeStructures;

  @AfterEach
  void clearSecurityContext() {
    SecurityContextHolder.clearContext();
  }

  @Test
  void allowsACallerHoldingThePermission() {
    signIn("PERM_FINANCE_FEE_STRUCTURE_READ");

    assertThat(feeStructures.list()).containsExactly("UG-APPLICATION-LOCAL");
  }

  @Test
  void deniesACallerWithoutThePermission() {
    signIn("PERM_FINANCE_FEE_STRUCTURE_CREATE", "ROLE_finance-officer");

    assertThatThrownBy(() -> feeStructures.list()).isInstanceOf(AuthorizationDeniedException.class);
  }

  private static void signIn(String... authorities) {
    SecurityContextHolder.getContext()
        .setAuthentication(new TestingAuthenticationToken("officer", "n/a", authorities));
  }

  static class FeeStructures {
    @RequiresPermission(value = "FINANCE_FEE_STRUCTURE_READ", name = "View fee structures")
    List<String> list() {
      return List.of("UG-APPLICATION-LOCAL");
    }
  }

  @Configuration
  @EnableMethodSecurity
  static class Config {
    @Bean
    static AnnotationTemplateExpressionDefaults templateDefaults() {
      return new AnnotationTemplateExpressionDefaults();
    }

    @Bean
    FeeStructures feeStructures() {
      return new FeeStructures();
    }
  }
}
