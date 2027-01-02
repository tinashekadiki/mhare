package zw.ac.uz.emhare.admissions.integration;

import java.util.List;
import java.util.UUID;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClientResponseException;
import zw.ac.uz.emhare.admissions.integration.http.CoreIdentityHttpService;
import zw.ac.uz.emhare.common.web.ServiceDependencyUnavailableException;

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

  public CoreInstitutionProfile institutionProfile(String authorization) {
    try {
      CoreInstitutionProfile profile = coreIdentityHttpService.institutionProfile(authorization);
      if (profile == null) {
        throw new ServiceDependencyUnavailableException(
            "Core Identity returned an empty institution profile.", null);
      }
      return profile;
    } catch (ServiceDependencyUnavailableException exception) {
      throw exception;
    } catch (RestClientResponseException exception) {
      throw unavailable(exception);
    } catch (RuntimeException exception) {
      throw unavailable(exception);
    }
  }

  public OfficialNameSynchronizationResponse synchronizeOfficialName(
      String authorization, UUID userId, OfficialNameSynchronizationRequest request) {
    try {
      OfficialNameSynchronizationResponse response =
          coreIdentityHttpService.synchronizeOfficialName(authorization, userId, request);
      if (response == null) {
        throw new ServiceDependencyUnavailableException(
            "Core Identity returned no official-name synchronization result.", null);
      }
      return response;
    } catch (ServiceDependencyUnavailableException exception) {
      throw exception;
    } catch (RuntimeException exception) {
      throw unavailable(exception);
    }
  }

  private ServiceDependencyUnavailableException unavailable(Throwable cause) {
    return new ServiceDependencyUnavailableException(
        "Core Identity is unavailable, so the current user cannot be synchronized.", cause);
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
    public CoreCurrentUserProfile(
        CoreUserSummary user,
        List<CoreRoleAssignmentSummary> roleAssignments,
        List<String> realmRoles,
        List<String> effectivePermissionCodes,
        boolean operationalAccess) {
      this(user, roleAssignments, realmRoles, effectivePermissionCodes, operationalAccess, null);
    }

    public CoreCurrentUserProfile(
        CoreUserSummary user, List<CoreRoleAssignmentSummary> roleAssignments) {
      this(user, roleAssignments, List.of(), List.of(), false, null);
    }

    /** Core confirms the authenticated realm role and the active audit identity (FR-ROLE-018). */
    public boolean hasSystemWideAdmissionsAccess() {
      return operationalAccess
          && user != null
          && user.id() != null
          && "ACTIVE".equals(user.status())
          && realmRoles != null
          && realmRoles.contains("system-admin");
    }

    public boolean canReviewAcademicUnit(UUID academicUnitId) {
      return academicUnitId != null
          && user != null
          && "ACTIVE".equals(user.status())
          && (hasSystemWideAdmissionsAccess()
              || academicUnitScopes("ADMISSIONS_ACADEMIC_UNIT_RECOMMEND").contains(academicUnitId));
    }

    public boolean hasEffectivePermission(String capabilityCode) {
      return (capabilityCode.startsWith("ADMISSIONS_") && hasSystemWideAdmissionsAccess())
          || (effectivePermissionCodes != null
              && effectivePermissionCodes.contains(capabilityCode));
    }

    public boolean hasCapability(String capabilityCode) {
      return hasEffectivePermission(capabilityCode)
          || (authorizationAccess != null
              && authorizationAccess.grants() != null
              && authorizationAccess.grants().stream()
                  .anyMatch(grant -> capabilityCode.equals(grant.capabilityCode())));
    }

    public List<UUID> academicUnitScopes(String capabilityCode) {
      java.util.LinkedHashSet<UUID> unitIds = new java.util.LinkedHashSet<>();
      if (authorizationAccess != null && authorizationAccess.grants() != null) {
        authorizationAccess.grants().stream()
            .filter(grant -> capabilityCode.equals(grant.capabilityCode()))
            .filter(grant -> "ACADEMIC_UNIT".equals(grant.scopeType()))
            .map(AuthorizationGrantSummary::scopeId)
            .filter(java.util.Objects::nonNull)
            .forEach(unitIds::add);
      }
      if (roleAssignments != null && "ADMISSIONS_ACADEMIC_UNIT_RECOMMEND".equals(capabilityCode)) {
        roleAssignments.stream()
            .filter(role -> "ACADEMIC_UNIT_STAFF".equals(role.roleCode()))
            .map(CoreRoleAssignmentSummary::academicUnitId)
            .filter(java.util.Objects::nonNull)
            .forEach(unitIds::add);
      }
      return List.copyOf(unitIds);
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

  public record CoreUserSummary(
      UUID id,
      UUID keycloakUserId,
      String username,
      String email,
      String displayName,
      String status,
      String phoneNumber) {
    public CoreUserSummary(
        UUID id,
        UUID keycloakUserId,
        String username,
        String email,
        String displayName,
        String status) {
      this(id, keycloakUserId, username, email, displayName, status, null);
    }
  }

  public record CoreRoleAssignmentSummary(
      UUID id, UUID roleId, String roleCode, String roleName, UUID academicUnitId) {}

  public record OfficialNameSynchronizationRequest(
      UUID sourceRequestId,
      UUID sourceApplicationId,
      UUID sourceDocumentId,
      String firstName,
      String middleNames,
      String lastName,
      String approvalReason) {}

  public record OfficialNameSynchronizationResponse(
      UUID id,
      UUID sourceRequestId,
      UUID userId,
      String firstName,
      String middleNames,
      String lastName,
      java.time.Instant synchronizedAt) {}

  public record CoreInstitutionProfile(
      UUID id,
      String code,
      String name,
      String legalName,
      String registrarName,
      String defaultCurrencyCode,
      String countryCode,
      String timezone,
      String contactDetailsJson,
      String brandingJson,
      String bankDetailsJson,
      String legacyCode) {
    public CoreInstitutionProfile(
        UUID id,
        String code,
        String name,
        String legalName,
        String defaultCurrencyCode,
        String countryCode,
        String timezone,
        String contactDetailsJson,
        String brandingJson,
        String legacyCode) {
      this(
          id,
          code,
          name,
          legalName,
          null,
          defaultCurrencyCode,
          countryCode,
          timezone,
          contactDetailsJson,
          brandingJson,
          null,
          legacyCode);
    }
  }
}
