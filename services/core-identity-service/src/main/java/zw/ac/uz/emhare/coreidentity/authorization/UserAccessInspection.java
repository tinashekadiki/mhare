package zw.ac.uz.emhare.coreidentity.authorization;

import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import zw.ac.uz.emhare.coreidentity.integration.KeycloakAuthorizationProjectionClient;

/** Administrative read model only. Never used to grant access. @author Tinashe K */
@Service
public class UserAccessInspection {
  private final JdbcTemplate jdbc;
  private final AuthorizationPolicyService policy;
  private final KeycloakAuthorizationProjectionClient keycloak;

  public UserAccessInspection(
      JdbcTemplate jdbc,
      AuthorizationPolicyService policy,
      KeycloakAuthorizationProjectionClient keycloak) {
    this.jdbc = jdbc;
    this.policy = policy;
    this.keycloak = keycloak;
  }

  public record Permission(
      String permissionName, String roleName, String scopeType, UUID scopeId, String groupPath) {}

  public record Result(
      List<Permission> grants, List<EffectiveAccessConflict> conflicts, long permissionEpoch) {}

  public Result inspect(UUID userId) {
    var subjects =
        jdbc.query(
            """
        select case when exists(
          select 1 from authorization_assignments where principal_type='GROUP' and deleted_at is null
            and status='ACTIVE' and starts_at<=now() and (ends_at is null or ends_at>now())
        ) then keycloak_user_id end from users where id=? and deleted_at is null and status='ACTIVE'
        """,
            (row, index) -> row.getObject(1, UUID.class),
            userId);
    if (subjects.isEmpty()) return new Result(List.of(), List.of(), 0);
    var subject = subjects.getFirst();
    var groups = subject == null ? Set.<String>of() : keycloak.userGroupPaths(subject);
    var access = policy.effectiveAccess(userId, groups);
    var permissions = new LinkedHashSet<Permission>();
    if (!access.grants().isEmpty()) {
      var assignments = new HashMap<UUID, String>();
      var roles = new HashMap<UUID, String>();
      var names = new HashMap<String, String>();
      var ids =
          access.grants().stream()
              .map(EffectiveCapabilityGrant::assignmentId)
              .distinct()
              .toArray(UUID[]::new);
      var codes =
          access.grants().stream()
              .map(EffectiveCapabilityGrant::capabilityCode)
              .distinct()
              .toArray(String[]::new);
      jdbc.query(
          """
          select a.id,b.name,case when a.principal_type='GROUP' then a.principal_reference end
          from authorization_assignments a join authorization_role_bundles b on b.id=a.role_bundle_id
          where a.id = any(?)
          """,
          row -> {
            var id = row.getObject(1, UUID.class);
            roles.put(id, row.getString(2));
            assignments.put(id, row.getString(3));
          },
          (Object) ids);
      jdbc.query(
          "select code,name from authorization_capabilities where code=any(?) and deleted_at is null",
          row -> {
            names.put(row.getString(1), row.getString(2));
          },
          (Object) codes);
      for (var grant : access.grants())
        permissions.add(
            new Permission(
                names.getOrDefault(grant.capabilityCode(), grant.capabilityCode()),
                roles.getOrDefault(grant.assignmentId(), grant.roleCode()),
                grant.scopeType().name(),
                grant.scopeId(),
                assignments.get(grant.assignmentId())));
    }
    // Existing accounts may still hold classic grants during reconciliation.
    permissions.addAll(
        jdbc.query(
            """
        select distinct p.name,r.name,case when a.academic_unit_id is not null then 'ACADEMIC_UNIT'
          when r.code='APPLICANT' then 'SELF' else 'INSTITUTION' end,a.academic_unit_id
        from user_role_assignments a join roles r on r.id=a.role_id
        join role_permissions rp on rp.role_id=a.role_id and rp.deleted_at is null
        join permissions p on p.id=rp.permission_id and p.deleted_at is null
        where a.user_id=? and a.deleted_at is null and a.starts_at<=now() and (a.ends_at is null or a.ends_at>now())
        """,
            (row, index) ->
                new Permission(
                    row.getString(1),
                    row.getString(2),
                    row.getString(3),
                    row.getObject(4, UUID.class),
                    null),
            userId));
    return new Result(List.copyOf(permissions), access.conflicts(), access.permissionEpoch());
  }
}
