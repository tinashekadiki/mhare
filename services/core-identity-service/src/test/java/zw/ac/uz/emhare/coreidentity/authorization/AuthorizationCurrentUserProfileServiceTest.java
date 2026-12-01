package zw.ac.uz.emhare.coreidentity.authorization;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.Authentication;
import zw.ac.uz.emhare.common.security.EmhareCurrentUser;
import zw.ac.uz.emhare.coreidentity.rbac.CoreUserSummary;
import zw.ac.uz.emhare.coreidentity.rbac.CurrentUserProfile;
import zw.ac.uz.emhare.coreidentity.rbac.domain.model.PlatformUser;
import zw.ac.uz.emhare.coreidentity.rbac.infrastructure.persistence.PlatformUserRepository;

/** First-session effective-access resolution tests. @author Tinashe K */
class AuthorizationCurrentUserProfileServiceTest {

  @Test
  void resolvesTheCoreUserByKeycloakSubjectWhenTheTokenHasNoLocalUserClaim() {
    AuthorizationPolicyService policyService = mock(AuthorizationPolicyService.class);
    AuthorizationAuthenticationGroups authenticationGroups =
        mock(AuthorizationAuthenticationGroups.class);
    PlatformUserRepository users = mock(PlatformUserRepository.class);
    Authentication authentication = mock(Authentication.class);
    PlatformUser platformUser = mock(PlatformUser.class);
    UUID keycloakUserId = UUID.randomUUID();
    UUID localUserId = UUID.randomUUID();
    Set<String> groups = Set.of("/faculties/engineering/admissions");
    EffectiveAccessSummary expected =
        new EffectiveAccessSummary(localUserId, List.of(), List.of(), 1);
    EmhareCurrentUser currentUser =
        new EmhareCurrentUser(
            keycloakUserId,
            null,
            "officer@example.test",
            "officer@example.test",
            "Faculty officer",
            Set.of());
    when(users.findByKeycloakUserId(keycloakUserId)).thenReturn(Optional.of(platformUser));
    when(platformUser.getId()).thenReturn(localUserId);
    when(authenticationGroups.from(authentication)).thenReturn(groups);
    when(policyService.effectiveAccess(localUserId, groups)).thenReturn(expected);
    AuthorizationCurrentUserProfileService service =
        new AuthorizationCurrentUserProfileService(policyService, authenticationGroups, users);

    EffectiveAccessSummary result = service.effectiveAccess(currentUser, authentication);

    assertThat(result).isSameAs(expected);
    verify(policyService).effectiveAccess(localUserId, groups);
  }

  @Test
  void prefersLocalClaimAndFallsBackFromAnUnknownKeycloakSubjectToEmail() {
    AuthorizationPolicyService policyService = mock(AuthorizationPolicyService.class);
    AuthorizationAuthenticationGroups authenticationGroups =
        mock(AuthorizationAuthenticationGroups.class);
    PlatformUserRepository users = mock(PlatformUserRepository.class);
    Authentication authentication = mock(Authentication.class);
    AuthorizationCurrentUserProfileService service =
        new AuthorizationCurrentUserProfileService(policyService, authenticationGroups, users);
    UUID localUserId = UUID.randomUUID();
    Set<String> groups = Set.of("/admissions");
    EffectiveAccessSummary localAccess =
        new EffectiveAccessSummary(localUserId, List.of(), List.of(), 2);
    when(authenticationGroups.from(authentication)).thenReturn(groups);
    when(policyService.effectiveAccess(localUserId, groups)).thenReturn(localAccess);

    EmhareCurrentUser localClaim =
        new EmhareCurrentUser(
            UUID.randomUUID(), localUserId, "local@uz.ac.zw", "local", "Local", Set.of());
    assertThat(service.effectiveAccess(localClaim, authentication)).isSameAs(localAccess);

    UUID unknownSubject = UUID.randomUUID();
    PlatformUser emailUser = mock(PlatformUser.class);
    when(users.findByKeycloakUserId(unknownSubject)).thenReturn(Optional.empty());
    when(users.findByEmail("email@uz.ac.zw")).thenReturn(Optional.of(emailUser));
    when(emailUser.getId()).thenReturn(localUserId);
    EmhareCurrentUser emailFallback =
        new EmhareCurrentUser(
            unknownSubject, null, "email@uz.ac.zw", "email", "Email user", Set.of());
    assertThat(service.effectiveAccess(emailFallback, authentication)).isSameAs(localAccess);
  }

  @Test
  void rejectsUnlinkedOrAbsentAuthenticatedUsers() {
    AuthorizationPolicyService policyService = mock(AuthorizationPolicyService.class);
    AuthorizationAuthenticationGroups authenticationGroups =
        mock(AuthorizationAuthenticationGroups.class);
    PlatformUserRepository users = mock(PlatformUserRepository.class);
    AuthorizationCurrentUserProfileService service =
        new AuthorizationCurrentUserProfileService(policyService, authenticationGroups, users);
    Authentication authentication = mock(Authentication.class);
    UUID subject = UUID.randomUUID();
    when(users.findByKeycloakUserId(subject)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.effectiveAccess(null, authentication))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("not linked");
    assertThatThrownBy(
            () ->
                service.effectiveAccess(
                    new EmhareCurrentUser(subject, null, " ", "unknown", "Unknown", Set.of()),
                    authentication))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("not linked");
    assertThatThrownBy(
            () ->
                service.effectiveAccess(
                    new EmhareCurrentUser(null, null, null, "unknown", "Unknown", Set.of()),
                    authentication))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("not linked");
  }

  @Test
  void enrichesExistingProfileWithDynamicCapabilitiesAndOperationalAccess() {
    AuthorizationPolicyService policyService = mock(AuthorizationPolicyService.class);
    AuthorizationAuthenticationGroups authenticationGroups =
        mock(AuthorizationAuthenticationGroups.class);
    PlatformUserRepository users = mock(PlatformUserRepository.class);
    AuthorizationCurrentUserProfileService service =
        new AuthorizationCurrentUserProfileService(policyService, authenticationGroups, users);
    Authentication authentication = mock(Authentication.class);
    UUID userId = UUID.randomUUID();
    CoreUserSummary user =
        new CoreUserSummary(
            userId,
            UUID.randomUUID(),
            "officer",
            "officer@uz.ac.zw",
            null,
            "Officer",
            "ACTIVE",
            null);
    CurrentUserProfile profile =
        new CurrentUserProfile(
            user, List.of(), Set.of("staff"), Set.of("CORE_PROFILE_READ"), false, "{}");
    Set<String> groups = Set.of("/academic-units/engineering");
    EffectiveAccessSummary dynamicAccess =
        new EffectiveAccessSummary(
            userId,
            List.of(
                new EffectiveCapabilityGrant(
                    UUID.randomUUID(),
                    "ACADEMIC_UNIT_STAFF",
                    "ADMISSIONS_APPLICATION_REVIEW",
                    zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationScopeType
                        .INSTITUTION,
                    null)),
            List.of(),
            3);
    when(authenticationGroups.from(authentication)).thenReturn(groups);
    when(policyService.effectiveAccess(userId, groups)).thenReturn(dynamicAccess);

    assertThat(service.enrich(null, authentication)).isNull();
    CurrentUserProfile noUser =
        new CurrentUserProfile(null, List.of(), Set.of(), Set.of(), false, null);
    assertThat(service.enrich(noUser, authentication)).isSameAs(noUser);
    CurrentUserProfile enriched = service.enrich(profile, authentication);
    assertThat(enriched.effectivePermissionCodes())
        .containsExactlyInAnyOrder("CORE_PROFILE_READ", "ADMISSIONS_APPLICATION_REVIEW");
    assertThat(enriched.operationalAccess()).isTrue();
    assertThat(enriched.authorizationAccess()).isSameAs(dynamicAccess);

    EffectiveAccessSummary noDynamicGrants = new EffectiveAccessSummary(userId, null, null, 4);
    when(policyService.effectiveAccess(userId, groups)).thenReturn(noDynamicGrants);
    CurrentUserProfile alreadyOperational =
        new CurrentUserProfile(user, List.of(), Set.of(), Set.of(), true, "{}");
    assertThat(service.enrich(alreadyOperational, authentication).operationalAccess()).isTrue();
    CurrentUserProfile notOperational =
        new CurrentUserProfile(user, List.of(), Set.of(), Set.of(), false, "{}");
    assertThat(service.enrich(notOperational, authentication).operationalAccess()).isFalse();
  }

  @Test
  void doesNotGrantOperationalAccessForSelfServiceCapabilities() {
    AuthorizationPolicyService policyService = mock(AuthorizationPolicyService.class);
    AuthorizationAuthenticationGroups authenticationGroups =
        mock(AuthorizationAuthenticationGroups.class);
    PlatformUserRepository users = mock(PlatformUserRepository.class);
    AuthorizationCurrentUserProfileService service =
        new AuthorizationCurrentUserProfileService(policyService, authenticationGroups, users);
    Authentication authentication = mock(Authentication.class);
    UUID userId = UUID.randomUUID();
    CoreUserSummary user =
        new CoreUserSummary(
            userId,
            UUID.randomUUID(),
            "applicant",
            "applicant@example.test",
            null,
            "Applicant",
            "ACTIVE",
            null);
    CurrentUserProfile profile =
        new CurrentUserProfile(user, List.of(), Set.of("applicant"), Set.of(), false, "{}");
    Set<String> groups = Set.of();
    EffectiveAccessSummary selfServiceAccess =
        new EffectiveAccessSummary(
            userId,
            List.of(
                new EffectiveCapabilityGrant(
                    UUID.randomUUID(),
                    "APPLICANT",
                    "ADMISSIONS_APPLICATION_APPLY",
                    zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationScopeType
                        .SELF,
                    userId)),
            List.of(),
            1);
    when(authenticationGroups.from(authentication)).thenReturn(groups);
    when(policyService.effectiveAccess(userId, groups)).thenReturn(selfServiceAccess);

    CurrentUserProfile enriched = service.enrich(profile, authentication);

    assertThat(enriched.effectivePermissionCodes()).contains("ADMISSIONS_APPLICATION_APPLY");
    assertThat(enriched.operationalAccess()).isFalse();
  }
}
