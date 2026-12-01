package zw.ac.uz.emhare.coreidentity.authorization;

import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import zw.ac.uz.emhare.common.security.EmhareCurrentUser;
import zw.ac.uz.emhare.common.security.EmhareCurrentUserResolver;
import zw.ac.uz.emhare.common.security.permission.EffectivePermissionSource;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationScopeType;
import zw.ac.uz.emhare.coreidentity.rbac.domain.model.PlatformUser;
import zw.ac.uz.emhare.coreidentity.rbac.domain.model.UserStatus;
import zw.ac.uz.emhare.coreidentity.rbac.infrastructure.persistence.PlatformUserRepository;

/**
 * Core Identity's own answer to "which permissions does this caller have": read directly from the
 * authorization records instead of calling itself over HTTP. Other services reach the same answers
 * through {@code /api/core/authorization/*}.
 *
 * @author Tinashe K
 */
@Component
@Primary
public class CorePermissionSource implements EffectivePermissionSource {

  /** Every published role's current version and the assignable permissions it grants. */
  private static final String ROLE_PERMISSION_MAP_SQL =
      """
      SELECT bundle.code AS role_code, capability.code AS permission_code
      FROM authorization_role_bundles bundle
      JOIN authorization_role_versions role_version
        ON role_version.id = bundle.current_published_version_id
       AND role_version.deleted_at IS NULL
       AND role_version.status = 'PUBLISHED'
      JOIN authorization_role_version_grants grant_record
        ON grant_record.role_version_id = role_version.id
       AND grant_record.deleted_at IS NULL
      JOIN authorization_capabilities capability
        ON capability.id = grant_record.capability_id
       AND capability.deleted_at IS NULL
       AND capability.is_assignable = true
      JOIN authorization_role_scope_slots scope_slot
        ON scope_slot.id = grant_record.scope_slot_id
       AND scope_slot.deleted_at IS NULL
       AND (:anyScope OR scope_slot.scope_type = 'INSTITUTION')
      WHERE bundle.deleted_at IS NULL
        AND bundle.status = 'PUBLISHED'
      ORDER BY bundle.code, capability.code
      """;

  /**
   * Classic role permissions held institution-wide. Academic-unit assignments are excluded: a
   * permission granted for one faculty must not act as an institution-wide permission.
   */
  private static final String CLASSIC_INSTITUTION_PERMISSIONS_SQL =
      """
      SELECT DISTINCT permission.code
      FROM user_role_assignments assignment
      JOIN role_permissions role_permission
        ON role_permission.role_id = assignment.role_id
       AND role_permission.deleted_at IS NULL
      JOIN permissions permission
        ON permission.id = role_permission.permission_id
       AND permission.deleted_at IS NULL
      WHERE assignment.user_id = :userId
        AND assignment.deleted_at IS NULL
        AND (:anyScope OR assignment.academic_unit_id IS NULL)
        AND assignment.starts_at <= :asOf
        AND (assignment.ends_at IS NULL OR assignment.ends_at > :asOf)
      """;

  private final JdbcClient jdbcClient;
  private final AuthorizationPolicyService policyService;
  private final AuthorizationAuthenticationGroups authenticationGroups;
  private final EmhareCurrentUserResolver currentUserResolver;
  private final PlatformUserRepository platformUserRepository;
  private final Clock clock;

  public CorePermissionSource(
      JdbcClient jdbcClient,
      AuthorizationPolicyService policyService,
      AuthorizationAuthenticationGroups authenticationGroups,
      EmhareCurrentUserResolver currentUserResolver,
      PlatformUserRepository platformUserRepository,
      Clock clock) {
    this.jdbcClient = jdbcClient;
    this.policyService = policyService;
    this.authenticationGroups = authenticationGroups;
    this.currentUserResolver = currentUserResolver;
    this.platformUserRepository = platformUserRepository;
    this.clock = clock;
  }

  @Override
  @Transactional(readOnly = true)
  public Map<String, Set<String>> rolePermissionMap(Jwt caller) {
    return rolePermissionMap(false);
  }

  /**
   * Role map for other services. Their former guards accepted a grant at any scope and filter by
   * scope themselves (for example faculty reviewers see only their faculty's applications), so
   * scoped grants are included. Core's own checks use {@link #rolePermissionMap(Jwt)}, which counts
   * institution-wide grants only, as Core always has.
   */
  @Transactional(readOnly = true)
  public Map<String, Set<String>> rolePermissionMapAcrossScopes() {
    return rolePermissionMap(true);
  }

  private Map<String, Set<String>> rolePermissionMap(boolean anyScope) {
    Map<String, Set<String>> roles = new LinkedHashMap<>();
    jdbcClient
        .sql(ROLE_PERMISSION_MAP_SQL)
        .param("anyScope", anyScope)
        .query(
            (resultSet, rowNumber) -> {
              roles
                  .computeIfAbsent(resultSet.getString("role_code"), key -> new LinkedHashSet<>())
                  .add(resultSet.getString("permission_code"));
              return null;
            })
        .list();
    return roles;
  }

  /**
   * Institution-wide classic and governed permissions of an active user, without the side effects
   * of /me. Scoped grants (for example one academic unit) are left to the scoped checks.
   */
  @Override
  @Transactional(readOnly = true)
  public Set<String> userPermissions(Jwt caller) {
    return userPermissions(caller, false);
  }

  /** The caller's permissions for other services: grants at any scope, as /me reported them. */
  @Transactional(readOnly = true)
  public Set<String> userPermissionsAcrossScopes(Jwt caller) {
    return userPermissions(caller, true);
  }

  private Set<String> userPermissions(Jwt caller, boolean anyScope) {
    JwtAuthenticationToken authentication = new JwtAuthenticationToken(caller);
    Optional<UUID> userId =
        currentUserResolver.fromAuthentication(authentication).map(this::localUserId);
    if (userId.isEmpty() || userId.get() == null || !isActive(userId.get())) {
      return Set.of();
    }
    Set<String> permissions =
        new LinkedHashSet<>(
            jdbcClient
                .sql(CLASSIC_INSTITUTION_PERMISSIONS_SQL)
                .param("userId", userId.get())
                .param("anyScope", anyScope)
                .param("asOf", java.sql.Timestamp.from(clock.instant()))
                .query(String.class)
                .list());
    policyService
        .effectiveAccess(userId.get(), authenticationGroups.from(authentication))
        .grants()
        .stream()
        .filter(grant -> anyScope || grant.scopeType() == AuthorizationScopeType.INSTITUTION)
        .forEach(grant -> permissions.add(grant.capabilityCode()));
    return permissions;
  }

  private boolean isActive(UUID userId) {
    return platformUserRepository
        .findById(userId)
        .map(user -> user.getStatus() == UserStatus.ACTIVE)
        .orElse(false);
  }

  private UUID localUserId(EmhareCurrentUser currentUser) {
    if (currentUser.localUserId() != null) {
      return currentUser.localUserId();
    }
    if (currentUser.keycloakUserId() != null) {
      Optional<UUID> linked =
          platformUserRepository
              .findByKeycloakUserId(currentUser.keycloakUserId())
              .map(PlatformUser::getId);
      if (linked.isPresent()) {
        return linked.get();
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
