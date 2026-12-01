package zw.ac.uz.emhare.finance.integration;

import java.util.List;
import java.util.UUID;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClientResponseException;
import zw.ac.uz.emhare.common.web.ServiceDependencyUnavailableException;
import zw.ac.uz.emhare.finance.integration.http.CoreIdentityHttpService;

/** Resolves Core-owned dynamic Finance capabilities. @author Tinashe K */
@Component
public class CoreIdentityClient {
  private final CoreIdentityHttpService httpService;

  public CoreIdentityClient(CoreIdentityHttpService httpService) {
    this.httpService = httpService;
  }

  public CoreCurrentUserProfile syncCurrentUser(Authentication authentication) {
    try {
      CoreCurrentUserProfile profile =
          httpService.syncCurrentUser("Bearer " + token(authentication));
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
            "Core Identity rejected the Finance user context.", exception);
      }
      throw unavailable(exception);
    } catch (RuntimeException exception) {
      throw unavailable(exception);
    }
  }

  private String token(Authentication authentication) {
    if (authentication instanceof JwtAuthenticationToken jwt) {
      return jwt.getToken().getTokenValue();
    }
    throw new IllegalStateException("JWT authentication is required.");
  }

  private ServiceDependencyUnavailableException unavailable(Throwable cause) {
    return new ServiceDependencyUnavailableException(
        "Core Identity is unavailable, so Finance access cannot be verified.", cause);
  }

  public record CoreCurrentUserProfile(
      CoreUserSummary user,
      List<Object> roleAssignments,
      List<String> realmRoles,
      List<String> effectivePermissionCodes,
      boolean operationalAccess,
      AuthorizationAccessSummary authorizationAccess) {
    public boolean hasCapability(String code) {
      return (effectivePermissionCodes != null && effectivePermissionCodes.contains(code))
          || (authorizationAccess != null
              && authorizationAccess.grants() != null
              && authorizationAccess.grants().stream()
                  .anyMatch(grant -> code.equals(grant.capabilityCode())));
    }
  }

  public record CoreUserSummary(UUID id) {}

  public record AuthorizationAccessSummary(
      UUID userId, List<AuthorizationGrant> grants, List<Object> conflicts, long permissionEpoch) {}

  public record AuthorizationGrant(
      UUID assignmentId, String roleCode, String capabilityCode, String scopeType, UUID scopeId) {}
}
