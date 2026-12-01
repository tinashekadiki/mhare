package zw.ac.uz.emhare.coreidentity.rbac;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;
import zw.ac.uz.emhare.common.security.EmhareCurrentUser;
import zw.ac.uz.emhare.common.security.EmhareCurrentUserResolver;
import zw.ac.uz.emhare.coreidentity.authorization.AuthorizationAuthenticationGroups;
import zw.ac.uz.emhare.coreidentity.authorization.AuthorizationPolicyService;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationScopeType;
import zw.ac.uz.emhare.coreidentity.rbac.domain.model.PlatformUser;
import zw.ac.uz.emhare.coreidentity.rbac.domain.model.UserStatus;
import zw.ac.uz.emhare.coreidentity.rbac.infrastructure.persistence.PlatformUserRepository;

@Component("coreRbac")
public class CoreRbacGuard {

  private final EmhareCurrentUserResolver currentUserResolver;
  private final CoreIdentityService coreIdentityService;
  private final PlatformUserRepository platformUserRepository;
  private AuthorizationPolicyService authorizationPolicyService;
  private AuthorizationAuthenticationGroups authorizationAuthenticationGroups;

  public CoreRbacGuard(
      EmhareCurrentUserResolver currentUserResolver,
      CoreIdentityService coreIdentityService,
      PlatformUserRepository platformUserRepository) {
    this.currentUserResolver = currentUserResolver;
    this.coreIdentityService = coreIdentityService;
    this.platformUserRepository = platformUserRepository;
  }

  @Autowired
  void configureGovernedAuthorization(
      AuthorizationPolicyService policyService,
      AuthorizationAuthenticationGroups authenticationGroups) {
    this.authorizationPolicyService = policyService;
    this.authorizationAuthenticationGroups = authenticationGroups;
  }

  public boolean has(Authentication authentication, String permissionCode) {
    Optional<EmhareCurrentUser> currentUser =
        currentUserResolver.fromAuthentication(authentication);
    if (currentUser.isEmpty()) {
      return false;
    }
    return resolveLocalUser(currentUser.get())
        .filter(user -> user.getStatus() == UserStatus.ACTIVE)
        .map(
            user ->
                currentUser.get().hasRealmRole("system-admin")
                    || coreIdentityService.can(user.getId(), permissionCode, null).allowed()
                    || governedAllows(
                        authentication,
                        user.getId(),
                        permissionCode,
                        AuthorizationScopeType.INSTITUTION,
                        null))
        .orElse(false);
  }

  /**
   * Queue entry accepts a scoped grant; the queue itself restricts returned tasks to assignments.
   */
  public boolean hasAcrossScopes(Authentication authentication, String permissionCode) {
    Optional<EmhareCurrentUser> currentUser =
        currentUserResolver.fromAuthentication(authentication);
    if (currentUser.isEmpty()) return false;
    return resolveLocalUser(currentUser.get())
        .filter(user -> user.getStatus() == UserStatus.ACTIVE)
        .map(
            user ->
                currentUser.get().hasRealmRole("system-admin")
                    || coreIdentityService
                        .currentUserProfile(user.getId())
                        .effectivePermissionCodes()
                        .contains(permissionCode)
                    || governedHasAcrossScopes(authentication, user.getId(), permissionCode))
        .orElse(false);
  }

  public boolean hasScoped(
      Authentication authentication,
      String permissionCode,
      AuthorizationScopeType scopeType,
      UUID scopeId) {
    Optional<EmhareCurrentUser> currentUser =
        currentUserResolver.fromAuthentication(authentication);
    if (currentUser.isEmpty()) return false;
    return resolveLocalUser(currentUser.get())
        .filter(user -> user.getStatus() == UserStatus.ACTIVE)
        .map(
            user ->
                currentUser.get().hasRealmRole("system-admin")
                    || governedAllows(
                        authentication, user.getId(), permissionCode, scopeType, scopeId)
                    || (scopeType == AuthorizationScopeType.ACADEMIC_UNIT
                        && coreIdentityService
                            .can(user.getId(), permissionCode, scopeId)
                            .allowed()))
        .orElse(false);
  }

  private boolean governedAllows(
      Authentication authentication,
      UUID userId,
      String permissionCode,
      AuthorizationScopeType scopeType,
      UUID scopeId) {
    return authorizationPolicyService != null
        && authorizationPolicyService.allows(
            userId, groups(authentication), permissionCode, scopeType, scopeId);
  }

  private boolean governedHasAcrossScopes(
      Authentication authentication, UUID userId, String permissionCode) {
    return authorizationPolicyService != null
        && authorizationPolicyService
            .effectiveAccess(userId, groups(authentication))
            .capabilityCodes()
            .contains(permissionCode);
  }

  private Set<String> groups(Authentication authentication) {
    return authorizationAuthenticationGroups == null
        ? Set.of()
        : authorizationAuthenticationGroups.from(authentication);
  }

  private Optional<PlatformUser> resolveLocalUser(EmhareCurrentUser currentUser) {
    if (currentUser.localUserId() != null) {
      return platformUserRepository.findById(currentUser.localUserId());
    }
    if (currentUser.keycloakUserId() != null) {
      return platformUserRepository.findByKeycloakUserId(currentUser.keycloakUserId());
    }
    if (currentUser.email() != null) {
      return platformUserRepository.findByEmail(currentUser.email());
    }
    return Optional.empty();
  }
}
