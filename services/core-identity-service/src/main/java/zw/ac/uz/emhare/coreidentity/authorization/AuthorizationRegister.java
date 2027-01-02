package zw.ac.uz.emhare.coreidentity.authorization;

import jakarta.persistence.EntityManager;
import java.util.*;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import zw.ac.uz.emhare.common.persistence.RegisterReader;
import zw.ac.uz.emhare.coreidentity.CoreRegisterPage;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.*;

/** Read projections for governed access. @author Tinashe K */
@Service
@Transactional(readOnly = true)
public class AuthorizationRegister {
  private final RegisterReader reader;
  private final EntityManager manager;
  private final NamedParameterJdbcTemplate jdbc;

  public AuthorizationRegister(
      RegisterReader reader, EntityManager manager, NamedParameterJdbcTemplate jdbc) {
    this.reader = reader;
    this.manager = manager;
    this.jdbc = jdbc;
  }

  public record Option(String id, String code, String name) {}

  public record Queue<T>(List<T> items, long totalElements, Map<String, Long> counts) {}

  private static List<String> ids(Map<String, String> params) {
    var ids = List.of(params.getOrDefault("ids", "").split(","));
    if (ids.size() > 100) throw new IllegalArgumentException("Select up to 100 records.");
    return ids;
  }

  private Page<AuthorizationRoleBundle> bundles(Map<String, String> params, boolean published) {
    var scope = "from AuthorizationRoleBundle r where r.deletedAt is null";
    var bindings = new HashMap<String, Object>();
    if (published) scope += " and r.status=PUBLISHED and r.currentPublishedVersionId is not null";
    if (params.containsKey("ids")) {
      scope += " and r.id in :ids";
      bindings.put("ids", ids(params).stream().map(UUID::fromString).toList());
    }
    return reader.read(
        AuthorizationRoleBundle.class,
        scope,
        bindings,
        Map.of(
            "code",
            List.of("r.code"),
            "name",
            List.of("r.name", "r.description"),
            "status",
            List.of("r.status")),
        "r.name",
        params,
        CoreRegisterPage.request(params));
  }

  private Page<AuthorizationRoleVersion> versionPage(
      UUID roleId, Map<String, String> params, boolean published) {
    var scope =
        "from AuthorizationRoleVersion r join r.roleBundle b where b.id=:bundle and b.deletedAt is"
            + " null and r.deletedAt is null";
    var bindings = new HashMap<String, Object>();
    bindings.put("bundle", roleId);
    if (published) scope += " and r.status=PUBLISHED";
    if (params.containsKey("ids")) {
      scope += " and r.id in :ids";
      bindings.put("ids", ids(params).stream().map(UUID::fromString).toList());
    }
    return reader.read(
        AuthorizationRoleVersion.class,
        scope,
        bindings,
        Map.of(
            "versionNumber",
                List.of("r.versionNumber", "concat('Version ',cast(r.versionNumber as string))"),
            "status", List.of("r.status"),
            "changeSummary", List.of("r.changeSummary")),
        "r.versionNumber desc",
        params,
        CoreRegisterPage.request(params));
  }

  public CoreRegisterPage<Option> versionOptions(UUID roleId, Map<String, String> params) {
    return CoreRegisterPage.from(
        versionPage(roleId, params, true),
        row -> new Option(row.getId().toString(), "", "Version " + row.getVersionNumber()));
  }

  public CoreRegisterPage<Option> roleOptions(Map<String, String> params) {
    return CoreRegisterPage.from(
        bundles(params, true),
        role -> new Option(role.getId().toString(), role.getCode(), role.getName()));
  }

  public CoreRegisterPage<AuthorizationRoleBundleSummary> roles(Map<String, String> params) {
    var page = bundles(params, false);
    if (page.isEmpty()) return new CoreRegisterPage<>(List.of(), page.getTotalElements());
    if (Boolean.parseBoolean(params.get("summary"))) {
      // One bounded query for the page. Group membership is not a direct user assignment.
      var counts = new HashMap<UUID, long[]>();
      jdbc.query(
          """
          select b.id,
            (select count(distinct g.capability_id) from authorization_role_version_grants g
              join authorization_capabilities c on c.id=g.capability_id and c.deleted_at is null and c.is_assignable
              where g.deleted_at is null and g.role_version_id=coalesce(b.current_published_version_id,
                (select v.id from authorization_role_versions v where v.role_bundle_id=b.id
                 and v.deleted_at is null order by v.version_number desc limit 1))),
            (select count(distinct a.principal_reference) from authorization_assignments a
              where a.role_bundle_id=b.id and a.deleted_at is null and a.status='ACTIVE'
              and a.principal_type='USER' and a.starts_at<=now() and (a.ends_at is null or a.ends_at>now()))
          from authorization_role_bundles b where b.id in (:ids)
          """,
          Map.of("ids", page.stream().map(AuthorizationRoleBundle::getId).toList()),
          row -> {
            counts.put(row.getObject(1, UUID.class), new long[] {row.getLong(2), row.getLong(3)});
          });
      return CoreRegisterPage.from(
          page,
          role -> {
            var values = counts.get(role.getId());
            return AuthorizationRoleBundleSummary.from(role, List.of(), values[0], values[1]);
          });
    }
    // During a rolling release the previous portal needs the published and latest versions.
    // Preselect at most two per role in SQL. Never reconstruct the version history here.
    var versions =
        manager
            .createQuery(
                """
select v from AuthorizationRoleVersion v join v.roleBundle b
where b.id in :ids and (v.id=b.currentPublishedVersionId or
  v.versionNumber=(select max(latest.versionNumber) from AuthorizationRoleVersion latest
    where latest.roleBundle=b and latest.deletedAt is null))
order by v.versionNumber desc
""",
                AuthorizationRoleVersion.class)
            .setParameter("ids", page.stream().map(AuthorizationRoleBundle::getId).toList())
            .getResultList();
    var definitions = definitions(versions);
    var byRole =
        versions.stream()
            .collect(
                Collectors.groupingBy(
                    version -> version.getRoleBundle().getId(),
                    Collectors.mapping(
                        version -> definitions.get(version.getId()), Collectors.toList())));
    return CoreRegisterPage.from(
        page,
        role ->
            AuthorizationRoleBundleSummary.from(
                role, byRole.getOrDefault(role.getId(), List.of())));
  }

  public CoreRegisterPage<AuthorizationRoleVersionSummary> versions(
      UUID roleId, Map<String, String> params) {
    boolean details = params.containsKey("ids") || Boolean.parseBoolean(params.get("detail"));
    if (details && CoreRegisterPage.request(params).getPageSize() != 1) {
      throw new IllegalArgumentException("Choose one role version for permission details.");
    }
    var page = versionPage(roleId, params, Boolean.parseBoolean(params.get("published")));
    if (!details)
      return CoreRegisterPage.from(
          page, version -> AuthorizationRoleVersionSummary.from(version, List.of(), List.of()));
    var selected = definitions(page.getContent());
    return CoreRegisterPage.from(page, version -> selected.get(version.getId()));
  }

  private Map<UUID, AuthorizationRoleVersionSummary> definitions(
      List<AuthorizationRoleVersion> versions) {
    if (versions.isEmpty()) return Map.of();
    var versionIds = versions.stream().map(AuthorizationRoleVersion::getId).toList();
    var slots =
        manager
            .createQuery(
                "select s from AuthorizationRoleScopeSlot s where s.roleVersion.id in :ids"
                    + " order by s.slotKey",
                AuthorizationRoleScopeSlot.class)
            .setParameter("ids", versionIds)
            .getResultStream()
            .collect(
                Collectors.groupingBy(
                    s -> s.getRoleVersion().getId(),
                    Collectors.mapping(AuthorizationScopeSlotSummary::from, Collectors.toList())));
    var grants =
        manager
            .createQuery(
                """
select g from AuthorizationRoleVersionGrant g join fetch g.capability c join fetch g.scopeSlot
where g.roleVersion.id in :ids order by c.code
""",
                AuthorizationRoleVersionGrant.class)
            .setParameter("ids", versionIds)
            .getResultStream()
            .collect(
                Collectors.groupingBy(
                    g -> g.getRoleVersion().getId(),
                    Collectors.mapping(
                        AuthorizationCapabilityGrantSummary::from, Collectors.toList())));
    return versions.stream()
        .collect(
            Collectors.toMap(
                AuthorizationRoleVersion::getId,
                version ->
                    AuthorizationRoleVersionSummary.from(
                        version,
                        slots.getOrDefault(version.getId(), List.of()),
                        grants.getOrDefault(version.getId(), List.of()))));
  }

  private Page<AuthorizationCapability> capabilityPage(Map<String, String> params, boolean lookup) {
    var scope = "from AuthorizationCapability r where r.deletedAt is null";
    var bindings = new HashMap<String, Object>();
    if (lookup || Boolean.parseBoolean(params.get("assignable"))) scope += " and r.assignable=true";
    if (params.containsKey("serviceCode")) {
      scope += " and r.serviceCode=:service";
      bindings.put("service", params.get("serviceCode"));
    }
    if (params.containsKey("groupCode")) {
      scope +=
          " and function(jsonb_contains as Boolean, r.permissionGroups,"
              + " function('jsonb_build_array',function('jsonb_build_object','code',cast(:groupCode"
              + " as string))))=true";
      bindings.put("groupCode", params.get("groupCode"));
    }
    if (params.containsKey("ids")) {
      scope += " and r.code in :codes";
      bindings.put("codes", ids(params));
    }
    return reader.read(
        AuthorizationCapability.class,
        scope,
        bindings,
        Map.of(
            "code",
            List.of("r.code"),
            "name",
            List.of("r.name", "r.description"),
            "serviceCode",
            List.of("r.serviceCode"),
            "riskLevel",
            List.of("r.riskLevel")),
        "r.serviceCode,r.code",
        params,
        CoreRegisterPage.request(params));
  }

  public CoreRegisterPage<Option> capabilityOptions(Map<String, String> params) {
    return CoreRegisterPage.from(
        capabilityPage(params, true),
        row -> new Option(row.getCode(), row.getCode(), row.getName()));
  }

  public Queue<AuthorizationCapabilitySummary> capabilities(Map<String, String> params) {
    var page = capabilityPage(params, false);
    var counts =
        manager
            .createQuery(
                "select count(distinct r.serviceCode),count(case when r.assignable=true then 1 end)"
                    + " from AuthorizationCapability r",
                Object[].class)
            .getSingleResult();
    return new Queue<>(
        page.map(AuthorizationCapabilitySummary::from).getContent(),
        page.getTotalElements(),
        Map.of("services", (Long) counts[0], "assignable", (Long) counts[1]));
  }

  public CoreRegisterPage<Option> groupOptions(Map<String, String> params, boolean groups) {
    var page = CoreRegisterPage.request(params);
    String source =
        groups
            ? """
select permission->>'code' as code, max(permission->>'name') as name,count(*) as members
from authorization_capabilities cross join lateral jsonb_array_elements(permission_groups) permission
where deleted_at is null and is_assignable and service_code=:service group by permission->>'code'
"""
            : """
select service_code as code,service_code as name,count(*) as members from authorization_capabilities
where deleted_at is null and is_assignable group by service_code
""";
    String query =
        " from ("
            + source
            + ") grouped_permissions where (strpos(lower(code),lower(:search))>0 or"
            + " strpos(lower(name),lower(:search))>0)";
    var bindings = new HashMap<String, Object>();
    bindings.put("search", params.getOrDefault("search", "").trim());
    bindings.put("service", params.getOrDefault("serviceCode", ""));
    if (params.containsKey("ids")) {
      query += " and code in (:ids)";
      bindings.put("ids", ids(params));
    }
    bindings.put("size", page.getPageSize());
    bindings.put("offset", page.getOffset());
    long total = jdbc.queryForObject("select count(*)" + query, bindings, Long.class);
    var items =
        jdbc.query(
            "select code,name,members" + query + " order by name,code limit :size offset :offset",
            bindings,
            (row, index) ->
                new Option(
                    row.getString(1),
                    "",
                    row.getString(2) + " · " + row.getLong(3) + " permissions"));
    return new CoreRegisterPage<>(items, total);
  }

  public CoreRegisterPage<AuthorizationApprovalSummary> approvals(Map<String, String> params) {
    String scope =
        "from AuthorizationApprovalRequest r where r.deletedAt is null and r.status=PENDING";
    var bindings = new HashMap<String, Object>();
    if (params.containsKey("id")) {
      scope += " and r.id=:id";
      bindings.put("id", UUID.fromString(params.get("id")));
    }
    return CoreRegisterPage.from(
        reader.read(
            AuthorizationApprovalRequest.class,
            scope,
            bindings,
            Map.of(
                "actionCode",
                List.of("r.actionCode"),
                "targetType",
                List.of("r.targetType", "r.targetId"),
                "requestedAt",
                List.of("r.requestedAt", "r.requestedByUserId")),
            "r.requestedAt",
            params,
            CoreRegisterPage.request(params)),
        AuthorizationApprovalSummary::from);
  }

  public CoreRegisterPage<AuthorizationAssignmentSummary> assignments(
      AuthorizationPrincipalType type, String reference, Map<String, String> params) {
    if (reference.isBlank()) throw new IllegalArgumentException("Choose a principal.");
    var assignments =
        reader.read(
            AuthorizationAssignment.class,
            "from AuthorizationAssignment r where r.deletedAt is null and r.principalType=:type and"
                + " r.principalReference=:reference",
            Map.of("type", type, "reference", reference.trim()),
            Map.of(
                "roleName",
                List.of("r.roleBundle.name", "r.roleBundle.code"),
                "status",
                List.of("r.status"),
                "startsAt",
                List.of("r.startsAt", "r.endsAt")),
            "r.startsAt desc",
            params,
            CoreRegisterPage.request(params));
    if (assignments.isEmpty())
      return CoreRegisterPage.from(assignments, AuthorizationAssignmentSummary::from);
    var pending = new HashMap<UUID, String>();
    manager
        .createQuery(
            "select a from AuthorizationApprovalRequest a where a.targetId in :ids and a.status=PENDING",
            AuthorizationApprovalRequest.class)
        .setParameter("ids", assignments.stream().map(AuthorizationAssignment::getId).toList())
        .getResultList()
        .forEach(a -> pending.put(a.getTargetId(), a.getActionCode()));
    return CoreRegisterPage.from(
        assignments, a -> AuthorizationAssignmentSummary.from(a, pending.get(a.getId())));
  }

  public Queue<AuthorizationSyncSummary> sync(Map<String, String> params) {
    var page =
        reader.read(
            AuthorizationKeycloakSyncEvent.class,
            "from AuthorizationKeycloakSyncEvent r where r.deletedAt is null",
            Map.of(),
            Map.of(
                "actionCode",
                List.of("r.actionCode", "r.aggregateType", "r.aggregateId", "r.lastError"),
                "status",
                List.of("r.status"),
                "createdAt",
                List.of("r.createdAt")),
            "r.createdAt desc",
            params,
            CoreRegisterPage.request(params));
    var counts =
        manager
            .createQuery(
                "select count(case when r.status in ('FAILED','DRIFTED') then 1 end),count(case"
                    + " when r.status<>'SYNCED' then 1 end) from AuthorizationKeycloakSyncEvent r"
                    + " where r.deletedAt is null",
                Object[].class)
            .getSingleResult();
    return new Queue<>(
        page.map(AuthorizationSyncSummary::from).getContent(),
        page.getTotalElements(),
        Map.of("failed", (Long) counts[0], "pending", (Long) counts[1]));
  }
}
