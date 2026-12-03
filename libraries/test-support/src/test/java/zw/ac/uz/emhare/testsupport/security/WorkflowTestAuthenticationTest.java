package zw.ac.uz.emhare.testsupport.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static zw.ac.uz.emhare.testsupport.security.WorkflowTestAuthentication.asRealmUser;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.context.SecurityContextHolder;
import zw.ac.uz.emhare.common.persistence.MakerCheckerEntity;

/**
 * @author Tinashe K
 */
class WorkflowTestAuthenticationTest {
  @Test
  void restoresThePreviousCallerAfterBothCompletedAndFailedActions() {
    UUID sysadmin = UUID.randomUUID();
    var original = SecurityContextHolder.getContext();
    asRealmUser(
        sysadmin,
        "system-admin",
        () -> {
          assertThat(MakerCheckerEntity.canOverrideMakerChecker(sysadmin)).isTrue();
          assertThatThrownBy(
                  () ->
                      asRealmUser(
                          sysadmin,
                          "finance-officer",
                          () -> {
                            assertThat(MakerCheckerEntity.canOverrideMakerChecker(sysadmin))
                                .isFalse();
                            throw new IllegalStateException("test action failed");
                          }))
              .hasMessage("test action failed");
          assertThat(MakerCheckerEntity.canOverrideMakerChecker(sysadmin)).isTrue();
        });
    assertThat(SecurityContextHolder.getContext()).isSameAs(original);
  }
}
