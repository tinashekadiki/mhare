package zw.ac.uz.emhare.admissions.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.Authentication;
import zw.ac.uz.emhare.admissions.integration.CoreIdentityClient;
import zw.ac.uz.emhare.admissions.integration.CoreIdentityClient.CoreCurrentUserProfile;
import zw.ac.uz.emhare.admissions.integration.CoreIdentityClient.CoreUserSummary;
import zw.ac.uz.emhare.common.security.EmhareCurrentUser;
import zw.ac.uz.emhare.common.security.EmhareCurrentUserResolver;

/**
 * Dynamic role enforcement must use Core capabilities, not a hard-coded realm-role map. @author
 * Tinashe K
 */
class AdmissionsRbacGuardTest {

  @Test
  void acceptsMixedDynamicRoleCapabilityWithoutLegacyAdmissionsRealmRole() {
    EmhareCurrentUserResolver resolver = mock(EmhareCurrentUserResolver.class);
    CoreIdentityClient coreIdentityClient = mock(CoreIdentityClient.class);
    Authentication authentication = new TestingAuthenticationToken("user", "token");
    UUID userId = UUID.randomUUID();
    when(resolver.fromAuthentication(authentication))
        .thenReturn(
            Optional.of(
                new EmhareCurrentUser(
                    UUID.randomUUID(), userId, "mixed@uz.ac.zw", "mixed", "Mixed User", Set.of())));
    when(coreIdentityClient.syncCurrentUser(authentication))
        .thenReturn(
            new CoreCurrentUserProfile(
                new CoreUserSummary(
                    userId, UUID.randomUUID(), "mixed", "mixed@uz.ac.zw", "Mixed User", "ACTIVE"),
                List.of(),
                List.of(),
                List.of("ADMISSIONS_DECISION_MAKE"),
                true));

    AdmissionsRbacGuard guard = new AdmissionsRbacGuard(resolver, coreIdentityClient);

    assertThat(guard.has(authentication, "ADMISSIONS_DECISION_MAKE")).isTrue();
    assertThat(guard.has(authentication, "ADMISSIONS_PAYMENT_OVERRIDE")).isFalse();
  }
}
