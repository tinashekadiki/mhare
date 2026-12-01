package zw.ac.uz.emhare.studentrecords.security;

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
import zw.ac.uz.emhare.common.security.EmhareCurrentUser;
import zw.ac.uz.emhare.common.security.EmhareCurrentUserResolver;
import zw.ac.uz.emhare.studentrecords.integration.CoreIdentityClient;
import zw.ac.uz.emhare.studentrecords.integration.CoreIdentityClient.CoreCurrentUserProfile;
import zw.ac.uz.emhare.studentrecords.integration.CoreIdentityClient.CoreUserSummary;

/**
 * @author Tinashe K
 */
class StudentRecordsRbacGuardTest {

  @Test
  void acceptsMixedDynamicRoleCapabilityWithoutLegacyRegistryRealmRole() {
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
                new CoreUserSummary(userId),
                List.of(),
                List.of(),
                List.of("STUDENT_RECORDS_LIFECYCLE_REQUEST"),
                true,
                null));

    StudentRecordsRbacGuard guard = new StudentRecordsRbacGuard(resolver, coreIdentityClient);

    assertThat(guard.has(authentication, "STUDENT_RECORDS_LIFECYCLE_REQUEST")).isTrue();
    assertThat(guard.has(authentication, "STUDENT_RECORDS_LIFECYCLE_APPROVE")).isFalse();
  }

  @Test
  void keepsSystemAdminAsBootstrapRecoveryBypass() {
    EmhareCurrentUserResolver resolver = mock(EmhareCurrentUserResolver.class);
    CoreIdentityClient coreIdentityClient = mock(CoreIdentityClient.class);
    Authentication authentication = new TestingAuthenticationToken("admin", "token");
    when(resolver.fromAuthentication(authentication))
        .thenReturn(
            Optional.of(
                new EmhareCurrentUser(
                    UUID.randomUUID(),
                    UUID.randomUUID(),
                    "admin@uz.ac.zw",
                    "admin",
                    "Admin",
                    Set.of("system-admin"))));

    StudentRecordsRbacGuard guard = new StudentRecordsRbacGuard(resolver, coreIdentityClient);

    assertThat(guard.has(authentication, "STUDENT_RECORDS_LIFECYCLE_APPROVE")).isTrue();
  }
}
