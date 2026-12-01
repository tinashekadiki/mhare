package zw.ac.uz.emhare.coreidentity.rbac;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.Authentication;
import zw.ac.uz.emhare.common.security.EmhareCurrentUser;
import zw.ac.uz.emhare.common.security.EmhareCurrentUserResolver;
import zw.ac.uz.emhare.coreidentity.authorization.AuthorizationAuthenticationGroups;
import zw.ac.uz.emhare.coreidentity.authorization.AuthorizationPolicyService;
import zw.ac.uz.emhare.coreidentity.authorization.EffectiveAccessSummary;
import zw.ac.uz.emhare.coreidentity.authorization.EffectiveCapabilityGrant;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationScopeType;
import zw.ac.uz.emhare.coreidentity.rbac.domain.model.PlatformUser;
import zw.ac.uz.emhare.coreidentity.rbac.domain.model.UserStatus;
import zw.ac.uz.emhare.coreidentity.rbac.infrastructure.persistence.PlatformUserRepository;

/** Local, bootstrap, legacy, and governed Core authorization paths. @author Tinashe K */
class CoreRbacGuardTest {

  @Test
  void deniesMissingInactiveAndUnlinkedUsersIncludingBootstrapAdministrator() {
    Fixture fixture = new Fixture();
    when(fixture.currentUserResolver.fromAuthentication(fixture.authentication))
        .thenReturn(Optional.empty());
    assertThat(fixture.guard.has(fixture.authentication, "CORE_USER_MANAGE")).isFalse();
    assertThat(fixture.guard.hasAcrossScopes(fixture.authentication, "CORE_USER_MANAGE")).isFalse();
    assertThat(
            fixture.guard.hasScoped(
                fixture.authentication,
                "CORE_USER_MANAGE",
                AuthorizationScopeType.INSTITUTION,
                null))
        .isFalse();

    UUID keycloakId = UUID.randomUUID();
    EmhareCurrentUser bootstrap =
        new EmhareCurrentUser(
            keycloakId,
            null,
            "system.admin@example.test",
            "system.admin",
            "System Admin",
            Set.of("system-admin"));
    PlatformUser invited = mock(PlatformUser.class);
    when(invited.getStatus()).thenReturn(UserStatus.INVITED);
    when(fixture.currentUserResolver.fromAuthentication(fixture.authentication))
        .thenReturn(Optional.of(bootstrap));
    when(fixture.users.findByKeycloakUserId(keycloakId)).thenReturn(Optional.of(invited));
    assertThat(fixture.guard.has(fixture.authentication, "CORE_USER_MANAGE")).isFalse();

    EmhareCurrentUser unlinked =
        new EmhareCurrentUser(null, null, null, "unknown", "Unknown", Set.of());
    when(fixture.currentUserResolver.fromAuthentication(fixture.authentication))
        .thenReturn(Optional.of(unlinked));
    assertThat(fixture.guard.has(fixture.authentication, "CORE_USER_MANAGE")).isFalse();
    assertThat(fixture.guard.hasAcrossScopes(fixture.authentication, "CORE_USER_MANAGE")).isFalse();
    assertThat(
            fixture.guard.hasScoped(
                fixture.authentication,
                "CORE_USER_MANAGE",
                AuthorizationScopeType.ACADEMIC_UNIT,
                UUID.randomUUID()))
        .isFalse();
  }

  @Test
  void permitsActiveBootstrapLegacyAndGovernedInstitutionCapabilities() {
    Fixture bootstrap = new Fixture();
    ActiveIdentity bootstrapIdentity =
        bootstrap.activeIdentity(Set.of("system-admin"), Resolution.LOCAL);
    assertThat(bootstrap.guard.has(bootstrap.authentication, "CORE_USER_MANAGE")).isTrue();
    assertThat(bootstrap.guard.hasAcrossScopes(bootstrap.authentication, "CORE_USER_MANAGE"))
        .isTrue();
    assertThat(
            bootstrap.guard.hasScoped(
                bootstrap.authentication,
                "CORE_USER_MANAGE",
                AuthorizationScopeType.ACADEMIC_UNIT,
                UUID.randomUUID()))
        .isTrue();

    Fixture legacy = new Fixture();
    ActiveIdentity legacyIdentity = legacy.activeIdentity(Set.of(), Resolution.KEYCLOAK);
    when(legacy.coreIdentityService.can(legacyIdentity.localUserId(), "CORE_USER_MANAGE", null))
        .thenReturn(new RbacDecision(legacyIdentity.localUserId(), null, "CORE_USER_MANAGE", true));
    assertThat(legacy.guard.has(legacy.authentication, "CORE_USER_MANAGE")).isTrue();

    Fixture governed = new Fixture();
    ActiveIdentity governedIdentity = governed.activeIdentity(Set.of(), Resolution.EMAIL);
    when(governed.coreIdentityService.can(governedIdentity.localUserId(), "CORE_USER_MANAGE", null))
        .thenReturn(
            new RbacDecision(governedIdentity.localUserId(), null, "CORE_USER_MANAGE", false));
    governed.configureGoverned(Set.of("/administrators"));
    when(governed.policyService.allows(
            governedIdentity.localUserId(),
            Set.of("/administrators"),
            "CORE_USER_MANAGE",
            AuthorizationScopeType.INSTITUTION,
            null))
        .thenReturn(true);
    assertThat(governed.guard.has(governed.authentication, "CORE_USER_MANAGE")).isTrue();

    assertThat(bootstrapIdentity.localUserId()).isNotNull();
  }

  @Test
  void resolvesAcrossScopePermissionFromLegacyProfileOrGovernedCapabilities() {
    Fixture legacy = new Fixture();
    ActiveIdentity legacyIdentity = legacy.activeIdentity(Set.of(), Resolution.LOCAL);
    when(legacy.coreIdentityService.currentUserProfile(legacyIdentity.localUserId()))
        .thenReturn(
            new CurrentUserProfile(
                null, List.of(), Set.of(), Set.of("ADMISSIONS_APPLICATION_REVIEW"), true, null));
    assertThat(legacy.guard.hasAcrossScopes(legacy.authentication, "ADMISSIONS_APPLICATION_REVIEW"))
        .isTrue();

    Fixture governed = new Fixture();
    ActiveIdentity governedIdentity = governed.activeIdentity(Set.of(), Resolution.LOCAL);
    when(governed.coreIdentityService.currentUserProfile(governedIdentity.localUserId()))
        .thenReturn(new CurrentUserProfile(null, List.of(), Set.of(), Set.of(), false, null));
    governed.configureGoverned(Set.of());
    when(governed.policyService.effectiveAccess(governedIdentity.localUserId(), Set.of()))
        .thenReturn(
            new EffectiveAccessSummary(
                governedIdentity.localUserId(),
                List.of(
                    new EffectiveCapabilityGrant(
                        UUID.randomUUID(),
                        "REVIEWER",
                        "ADMISSIONS_APPLICATION_REVIEW",
                        AuthorizationScopeType.INSTITUTION,
                        null)),
                List.of(),
                1));
    assertThat(
            governed.guard.hasAcrossScopes(
                governed.authentication, "ADMISSIONS_APPLICATION_REVIEW"))
        .isTrue();
  }

  @Test
  void appliesGovernedAndLegacyAcademicUnitScopeRulesAndFailsClosedWithoutEither() {
    UUID academicUnitId = UUID.randomUUID();
    Fixture governed = new Fixture();
    ActiveIdentity governedIdentity = governed.activeIdentity(Set.of(), Resolution.LOCAL);
    governed.configureGoverned(Set.of("/faculty"));
    when(governed.policyService.allows(
            governedIdentity.localUserId(),
            Set.of("/faculty"),
            "ADMISSIONS_ACADEMIC_UNIT_RECOMMEND",
            AuthorizationScopeType.ACADEMIC_UNIT,
            academicUnitId))
        .thenReturn(true);
    assertThat(
            governed.guard.hasScoped(
                governed.authentication,
                "ADMISSIONS_ACADEMIC_UNIT_RECOMMEND",
                AuthorizationScopeType.ACADEMIC_UNIT,
                academicUnitId))
        .isTrue();

    Fixture legacy = new Fixture();
    ActiveIdentity legacyIdentity = legacy.activeIdentity(Set.of(), Resolution.LOCAL);
    when(legacy.coreIdentityService.can(
            legacyIdentity.localUserId(), "ADMISSIONS_ACADEMIC_UNIT_RECOMMEND", academicUnitId))
        .thenReturn(
            new RbacDecision(
                legacyIdentity.localUserId(),
                academicUnitId,
                "ADMISSIONS_ACADEMIC_UNIT_RECOMMEND",
                true));
    assertThat(
            legacy.guard.hasScoped(
                legacy.authentication,
                "ADMISSIONS_ACADEMIC_UNIT_RECOMMEND",
                AuthorizationScopeType.ACADEMIC_UNIT,
                academicUnitId))
        .isTrue();

    Fixture denied = new Fixture();
    denied.activeIdentity(Set.of(), Resolution.LOCAL);
    assertThat(
            denied.guard.hasScoped(
                denied.authentication,
                "ADMISSIONS_ACADEMIC_UNIT_RECOMMEND",
                AuthorizationScopeType.INSTITUTION,
                null))
        .isFalse();

    Fixture configuredButDenied = new Fixture();
    ActiveIdentity deniedIdentity = configuredButDenied.activeIdentity(Set.of(), Resolution.LOCAL);
    configuredButDenied.configureGoverned(Set.of());
    when(configuredButDenied.coreIdentityService.currentUserProfile(deniedIdentity.localUserId()))
        .thenReturn(new CurrentUserProfile(null, List.of(), Set.of(), Set.of(), false, null));
    when(configuredButDenied.policyService.effectiveAccess(deniedIdentity.localUserId(), Set.of()))
        .thenReturn(
            new EffectiveAccessSummary(deniedIdentity.localUserId(), List.of(), List.of(), 0));
    assertThat(
            configuredButDenied.guard.hasAcrossScopes(
                configuredButDenied.authentication, "ADMISSIONS_APPLICATION_REVIEW"))
        .isFalse();
    assertThat(
            configuredButDenied.guard.hasScoped(
                configuredButDenied.authentication,
                "ADMISSIONS_APPLICATION_REVIEW",
                AuthorizationScopeType.INSTITUTION,
                null))
        .isFalse();
  }

  private enum Resolution {
    LOCAL,
    KEYCLOAK,
    EMAIL
  }

  private record ActiveIdentity(UUID localUserId, EmhareCurrentUser currentUser) {}

  private static final class Fixture {
    private final EmhareCurrentUserResolver currentUserResolver =
        mock(EmhareCurrentUserResolver.class);
    private final CoreIdentityService coreIdentityService = mock(CoreIdentityService.class);
    private final PlatformUserRepository users = mock(PlatformUserRepository.class);
    private final Authentication authentication = mock(Authentication.class);
    private final AuthorizationPolicyService policyService = mock(AuthorizationPolicyService.class);
    private final AuthorizationAuthenticationGroups authenticationGroups =
        mock(AuthorizationAuthenticationGroups.class);
    private final CoreRbacGuard guard =
        new CoreRbacGuard(currentUserResolver, coreIdentityService, users);

    private ActiveIdentity activeIdentity(Set<String> realmRoles, Resolution resolution) {
      UUID localUserId = UUID.randomUUID();
      UUID keycloakUserId = UUID.randomUUID();
      PlatformUser user = mock(PlatformUser.class);
      when(user.getId()).thenReturn(localUserId);
      when(user.getStatus()).thenReturn(UserStatus.ACTIVE);
      EmhareCurrentUser currentUser =
          new EmhareCurrentUser(
              resolution == Resolution.EMAIL ? null : keycloakUserId,
              resolution == Resolution.LOCAL ? localUserId : null,
              "officer@uz.ac.zw",
              "officer",
              "Officer",
              realmRoles);
      when(currentUserResolver.fromAuthentication(authentication))
          .thenReturn(Optional.of(currentUser));
      switch (resolution) {
        case LOCAL -> when(users.findById(localUserId)).thenReturn(Optional.of(user));
        case KEYCLOAK ->
            when(users.findByKeycloakUserId(keycloakUserId)).thenReturn(Optional.of(user));
        case EMAIL -> when(users.findByEmail("officer@uz.ac.zw")).thenReturn(Optional.of(user));
      }
      return new ActiveIdentity(localUserId, currentUser);
    }

    private void configureGoverned(Set<String> groups) {
      guard.configureGovernedAuthorization(policyService, authenticationGroups);
      when(authenticationGroups.from(authentication)).thenReturn(groups);
    }
  }
}
