package zw.ac.uz.emhare.coreidentity.rbac;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.security.core.Authentication;
import zw.ac.uz.emhare.common.security.EmhareCurrentUser;
import zw.ac.uz.emhare.common.security.EmhareCurrentUserResolver;
import zw.ac.uz.emhare.coreidentity.rbac.domain.model.PlatformUser;
import zw.ac.uz.emhare.coreidentity.rbac.domain.model.UserStatus;
import zw.ac.uz.emhare.coreidentity.rbac.infrastructure.persistence.PlatformUserRepository;

/**
 * Queue entry is scope-aware without granting institution-wide administration. @author Tinashe K
 */
class CoreRbacQueueAccessTest {
  private final EmhareCurrentUserResolver resolver = mock(EmhareCurrentUserResolver.class);
  private final CoreIdentityService identity = mock(CoreIdentityService.class);
  private final PlatformUserRepository users = mock(PlatformUserRepository.class);
  private final Authentication authentication = mock(Authentication.class);
  private final CoreRbacGuard guard = new CoreRbacGuard(resolver, identity, users);
  private final UUID userId = UUID.randomUUID();

  @ParameterizedTest
  @ValueSource(booleans = {true, false})
  void queueAccessUsesActivePermissionsAcrossScopes(boolean granted) {
    currentUser(UserStatus.ACTIVE, Set.of());
    CurrentUserProfile profile = mock(CurrentUserProfile.class);
    when(identity.currentUserProfile(userId)).thenReturn(profile);
    when(profile.effectivePermissionCodes())
        .thenReturn(granted ? Set.of("CORE_WORKFLOW_TASK") : Set.of());
    assertThat(guard.hasAcrossScopes(authentication, "CORE_WORKFLOW_TASK")).isEqualTo(granted);
    verify(identity, never()).can(any(), any(), any());
  }

  @Test
  void queueAccessStillDeniesMissingAndDisabledUsers() {
    when(resolver.fromAuthentication(authentication)).thenReturn(Optional.empty());
    assertThat(guard.hasAcrossScopes(authentication, "CORE_WORKFLOW_TASK")).isFalse();
    currentUser(UserStatus.DISABLED, Set.of("system-admin"));
    assertThat(guard.hasAcrossScopes(authentication, "CORE_WORKFLOW_TASK")).isFalse();
    when(users.findById(userId)).thenReturn(Optional.empty());
    assertThat(guard.hasAcrossScopes(authentication, "CORE_WORKFLOW_TASK")).isFalse();
    verifyNoInteractions(identity);
  }

  @Test
  void activeSystemAdministratorKeepsQueueAccess() {
    currentUser(UserStatus.ACTIVE, Set.of("system-admin"));
    assertThat(guard.hasAcrossScopes(authentication, "CORE_WORKFLOW_TASK")).isTrue();
    verifyNoInteractions(identity);
  }

  private void currentUser(UserStatus status, Set<String> realmRoles) {
    when(resolver.fromAuthentication(authentication))
        .thenReturn(
            Optional.of(
                new EmhareCurrentUser(
                    UUID.randomUUID(),
                    userId,
                    "queue@example.test",
                    "queue",
                    "Queue Staff",
                    realmRoles)));
    PlatformUser user = mock(PlatformUser.class);
    when(user.getId()).thenReturn(userId);
    when(user.getStatus()).thenReturn(status);
    when(users.findById(userId)).thenReturn(Optional.of(user));
  }
}
