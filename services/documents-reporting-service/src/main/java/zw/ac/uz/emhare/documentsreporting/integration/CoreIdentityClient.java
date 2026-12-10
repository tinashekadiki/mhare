package zw.ac.uz.emhare.documentsreporting.integration;

import java.util.List;
import java.util.UUID;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClientResponseException;
import zw.ac.uz.emhare.common.web.ServiceDependencyUnavailableException;
import zw.ac.uz.emhare.documentsreporting.integration.http.CoreIdentityHttpService;

/**
 * Resolves the authoritative local user id used by document ownership projections. @author Tinashe
 * K
 */
@Component
public class CoreIdentityClient {

  private final CoreIdentityHttpService coreIdentityHttpService;

  public CoreIdentityClient(CoreIdentityHttpService coreIdentityHttpService) {
    this.coreIdentityHttpService = coreIdentityHttpService;
  }

  public CoreCurrentUserProfile syncCurrentUser(Authentication authentication) {
    try {
      return coreIdentityHttpService.syncCurrentUser("Bearer " + token(authentication));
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

  public boolean canUseStaffHelp(Authentication authentication) {
    return syncCurrentUser(authentication).operationalAccess();
  }

  private String token(Authentication authentication) {
    if (authentication instanceof JwtAuthenticationToken jwtAuthenticationToken) {
      return jwtAuthenticationToken.getToken().getTokenValue();
    }
    throw new IllegalStateException("JWT authentication is required.");
  }

  private ServiceDependencyUnavailableException unavailable(Throwable cause) {
    return new ServiceDependencyUnavailableException(
        "Core Identity is unavailable, so document ownership cannot be verified.", cause);
  }

  public record CoreCurrentUserProfile(
      CoreUserSummary user,
      List<String> effectivePermissionCodes,
      AuthorizationAccessSummary authorizationAccess,
      boolean operationalAccess) {
    public CoreCurrentUserProfile(
        CoreUserSummary user,
        List<String> effectivePermissionCodes,
        AuthorizationAccessSummary authorizationAccess) {
      this(user, effectivePermissionCodes, authorizationAccess, false);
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
      UUID userId, List<AuthorizationGrantSummary> grants, long permissionEpoch) {}

  public record AuthorizationGrantSummary(
      UUID assignmentId, String roleCode, String capabilityCode, String scopeType, UUID scopeId) {}

  public record CoreUserSummary(
      UUID id,
      UUID keycloakUserId,
      String username,
      String email,
      String displayName,
      String status) {}
}
