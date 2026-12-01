package zw.ac.uz.emhare.studentrecords.integration;

import java.util.List;
import java.util.UUID;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClientResponseException;
import zw.ac.uz.emhare.common.web.ServiceDependencyUnavailableException;
import zw.ac.uz.emhare.studentrecords.integration.http.CoreIdentityHttpService;

/**
 * @author Tinashe K
 */
@Component
public class CoreIdentityClient {

  private final CoreIdentityHttpService coreIdentityHttpService;

  public CoreIdentityClient(CoreIdentityHttpService coreIdentityHttpService) {
    this.coreIdentityHttpService = coreIdentityHttpService;
  }

  public UUID syncCurrentUserId(Authentication authentication) {
    CoreCurrentUserProfile profile = syncCurrentUser(authentication);
    if (profile.user() == null || profile.user().id() == null) {
      throw new ServiceDependencyUnavailableException(
          "Core Identity returned an incomplete current-user profile.", null);
    }
    return profile.user().id();
  }

  public CoreCurrentUserProfile syncCurrentUser(Authentication authentication) {
    try {
      CoreCurrentUserProfile profile =
          coreIdentityHttpService.syncCurrentUser("Bearer " + token(authentication));
      if (profile == null) {
        throw new ServiceDependencyUnavailableException(
            "Core Identity returned an empty current-user profile.", null);
      }
      return profile;
    } catch (ServiceDependencyUnavailableException exception) {
      throw exception;
    } catch (RestClientResponseException exception) {
      if (exception.getStatusCode().is4xxClientError()) {
        throw new AccessDeniedException(
            "Core Identity rejected the current user context.", exception);
      }
      throw unavailable(exception);
    } catch (RuntimeException exception) {
      throw unavailable(exception);
    }
  }

  private ServiceDependencyUnavailableException unavailable(Throwable cause) {
    return new ServiceDependencyUnavailableException(
        "Core Identity is unavailable, so Student Records access cannot be verified.", cause);
  }

  private String token(Authentication authentication) {
    if (authentication instanceof JwtAuthenticationToken jwtAuthenticationToken) {
      return jwtAuthenticationToken.getToken().getTokenValue();
    }
    throw new IllegalStateException("JWT authentication is required.");
  }

  public record CoreCurrentUserProfile(
      CoreUserSummary user,
      List<CoreRoleAssignmentSummary> roleAssignments,
      List<String> realmRoles,
      List<String> effectivePermissionCodes,
      boolean operationalAccess,
      AuthorizationAccessSummary authorizationAccess) {
    public CoreCurrentUserProfile(CoreUserSummary user) {
      this(user, List.of(), List.of(), List.of(), false, null);
    }

    public boolean hasCapability(String capabilityCode) {
      return (effectivePermissionCodes != null && effectivePermissionCodes.contains(capabilityCode))
          || (authorizationAccess != null
              && authorizationAccess.grants() != null
              && authorizationAccess.grants().stream()
                  .anyMatch(grant -> capabilityCode.equals(grant.capabilityCode())));
    }
  }

  public record AuthorizationAccessSummary(
      UUID userId,
      List<AuthorizationGrantSummary> grants,
      List<AuthorizationConflictSummary> conflicts,
      long permissionEpoch) {}

  public record AuthorizationGrantSummary(
      UUID assignmentId, String roleCode, String capabilityCode, String scopeType, UUID scopeId) {}

  public record AuthorizationConflictSummary(
      String severity, String capabilityACode, String capabilityBCode, String message) {}

  public record CoreRoleAssignmentSummary(
      UUID id, UUID roleId, String roleCode, String roleName, UUID academicUnitId) {}

  public record CoreUserSummary(UUID id) {}
}
