package zw.ac.uz.emhare.coreidentity.authorization;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import zw.ac.uz.emhare.common.security.EmhareCurrentUser;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationScopeType;
import zw.ac.uz.emhare.coreidentity.rbac.CurrentUserProfile;
import zw.ac.uz.emhare.coreidentity.rbac.domain.model.PlatformUser;
import zw.ac.uz.emhare.coreidentity.rbac.infrastructure.persistence.PlatformUserRepository;

/**
 * Adds governed dynamic access to the existing cross-service current-user contract. @author Tinashe
 * K
 */
@Service
public class AuthorizationCurrentUserProfileService {

  private final AuthorizationPolicyService policyService;
  private final AuthorizationAuthenticationGroups authenticationGroups;
  private final PlatformUserRepository platformUserRepository;

  public AuthorizationCurrentUserProfileService(
      AuthorizationPolicyService policyService,
      AuthorizationAuthenticationGroups authenticationGroups,
      PlatformUserRepository platformUserRepository) {
    this.policyService = policyService;
    this.authenticationGroups = authenticationGroups;
    this.platformUserRepository = platformUserRepository;
  }

  public EffectiveAccessSummary effectiveAccess(
      EmhareCurrentUser currentUser, Authentication authentication) {
    UUID localUserId = resolveLocalUserId(currentUser);
    if (localUserId == null) {
      throw new IllegalStateException("The authenticated user is not linked to Core Identity.");
    }
    return policyService.effectiveAccess(localUserId, authenticationGroups.from(authentication));
  }

  public CurrentUserProfile enrich(CurrentUserProfile profile, Authentication authentication) {
    if (profile == null || profile.user() == null) {
      return profile;
    }
    EffectiveAccessSummary authorizationAccess =
        policyService.effectiveAccess(
            profile.user().id(), authenticationGroups.from(authentication));
    Set<String> effectivePermissions = new LinkedHashSet<>(profile.effectivePermissionCodes());
    effectivePermissions.addAll(authorizationAccess.capabilityCodes());
    boolean operationalAccess =
        profile.operationalAccess()
            || authorizationAccess.grants().stream()
                .anyMatch(grant -> grant.scopeType() != AuthorizationScopeType.SELF);
    boolean awaitingApproval =
        !operationalAccess
            && "NONE".equals(profile.portalAccess())
            && Set.of("ACTIVE", "INVITED").contains(profile.user().status())
            && policyService.hasPendingAssignment(profile.user().id());
    return new CurrentUserProfile(
        profile.user(),
        profile.roleAssignments(),
        profile.realmRoles(),
        Set.copyOf(effectivePermissions),
        operationalAccess,
        profile.institutionBrandingJson(),
        authorizationAccess,
        awaitingApproval);
  }

  private UUID resolveLocalUserId(EmhareCurrentUser currentUser) {
    if (currentUser == null) {
      return null;
    }
    if (currentUser.localUserId() != null) {
      return currentUser.localUserId();
    }
    if (currentUser.keycloakUserId() != null) {
      UUID localUserId =
          platformUserRepository
              .findByKeycloakUserId(currentUser.keycloakUserId())
              .map(PlatformUser::getId)
              .orElse(null);
      if (localUserId != null) {
        return localUserId;
      }
    }
    if (currentUser.email() != null && !currentUser.email().isBlank()) {
      return platformUserRepository
          .findByEmail(currentUser.email())
          .map(PlatformUser::getId)
          .orElse(null);
    }
    return null;
  }
}
