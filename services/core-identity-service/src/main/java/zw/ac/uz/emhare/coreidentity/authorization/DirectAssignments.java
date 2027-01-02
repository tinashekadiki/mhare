package zw.ac.uz.emhare.coreidentity.authorization;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.*;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;
import zw.ac.uz.emhare.coreidentity.CoreRegisterPage;
import zw.ac.uz.emhare.coreidentity.rbac.domain.model.UserRoleAssignment;
import zw.ac.uz.emhare.coreidentity.rbac.infrastructure.persistence.UserRoleAssignmentRepository;

/**
 * Account-only assignments. An imported grant can still be effective in both stores.
 *
 * @author Tinashe K
 */
@Service
public class DirectAssignments {
  static final String ORIGINAL_REVOCATION = "REVOKE_DIRECT_ASSIGNMENT";
  private static final String SOURCES =
      """
    with managed as (
      select a.*, b.name as role_name, b.code as role_code
      from authorization_assignments a join authorization_role_bundles b on b.id=a.role_bundle_id
      where a.principal_type='USER' and a.principal_reference=:reference and a.deleted_at is null
    ), original as (
      select a.id,a.role_id,a.version,a.starts_at,a.ends_at,r.name as role_name,r.code as role_code,
        coalesce(a.academic_unit_id::text,case when r.code='APPLICANT' then 'SELF' else 'INSTITUTION' end) as scope
      from user_role_assignments a join roles r on r.id=a.role_id
      where a.user_id=:user and a.deleted_at is null and (a.ends_at is null or a.ends_at>now())
    ), linked as (
      select o.*, (
        select m.id from managed m
        where m.role_bundle_id=o.role_id and m.status='ACTIVE' and (m.ends_at is null or m.ends_at>now())
          and (m.starts_at=o.starts_at or (m.starts_at<=now() and o.starts_at<=now()))
          and array(select value from jsonb_each_text(m.scope_bindings))=array[o.scope]
        order by (m.id=o.id) desc,m.id limit 1
      ) as managed_id from original o
    )
    """;

  private final NamedParameterJdbcTemplate jdbc;
  private final UserRoleAssignmentRepository originals;
  private final ObjectMapper mapper;

  public DirectAssignments(
      NamedParameterJdbcTemplate jdbc,
      UserRoleAssignmentRepository originals,
      ObjectMapper mapper) {
    this.jdbc = jdbc;
    this.originals = originals;
    this.mapper = mapper;
  }

  public record Row(
      UUID id,
      UUID roleBundleId,
      String roleCode,
      String roleName,
      UUID roleVersionId,
      Map<String, String> scopeBindings,
      Instant startsAt,
      Instant endsAt,
      String status,
      boolean originalOnly,
      String pendingAction) {}

  @Transactional(readOnly = true)
  public CoreRegisterPage<Row> page(UUID userId, Map<String, String> params) {
    var page = CoreRegisterPage.request(params);
    var bindings =
        Map.of(
            "user",
            userId,
            "reference",
            userId.toString(),
            "limit",
            page.getPageSize(),
            "offset",
            page.getOffset());
    var sql =
        SOURCES
            + """
      , records as (
        select id,role_bundle_id,role_code,role_name,role_version_id,scope_bindings,starts_at,ends_at,status,false as original_only
        from managed
        union all
        select id,role_id,role_code,role_name,null,jsonb_build_object('scope',scope),starts_at,ends_at,'ACTIVE',true
        from linked where managed_id is null
      )
      """;
    var total = jdbc.queryForObject(sql + "select count(*) from records", bindings, Long.class);
    var items =
        jdbc.query(
            sql
                + """
        select r.*, (select case when r.original_only then 'REVOKE_ASSIGNMENT' else p.action_code end
          from authorization_approval_requests p where p.deleted_at is null and p.status='PENDING'
          and p.target_id=r.id and (p.action_code='REVOKE_DIRECT_ASSIGNMENT')=r.original_only
          order by p.requested_at limit 1) as pending_action
        from records r order by (status='ACTIVE' and (ends_at is null or ends_at>now())) desc,
          starts_at desc,id,original_only limit :limit offset :offset
        """,
            bindings,
            (row, index) -> {
              var end = row.getObject("ends_at", OffsetDateTime.class);
              return new Row(
                  row.getObject("id", UUID.class),
                  row.getObject("role_bundle_id", UUID.class),
                  row.getString("role_code"),
                  row.getString("role_name"),
                  row.getObject("role_version_id", UUID.class),
                  mapper.readValue(
                      row.getString("scope_bindings"), new TypeReference<Map<String, String>>() {}),
                  row.getTimestamp("starts_at").toInstant(),
                  end == null ? null : end.toInstant(),
                  row.getString("status"),
                  row.getBoolean("original_only"),
                  row.getString("pending_action"));
            });
    return new CoreRegisterPage<>(items, total);
  }

  /** Bind the approval to the exact records and versions visible when it was requested. */
  Map<String, String> versions(UUID userId, UUID targetId, boolean originalOnly) {
    var versions = new LinkedHashMap<String, String>();
    jdbc.query(
        SOURCES
            + "select id,version from linked where "
            + (originalOnly ? "managed_id is null and id=:id" : "managed_id=:id"),
        Map.of("user", userId, "reference", userId.toString(), "id", targetId),
        row -> {
          versions.put(row.getString("id"), row.getString("version"));
        });
    return versions;
  }

  UserRoleAssignment requireOriginal(UUID id, UUID userId) {
    return originals
        .findById(id)
        .filter(a -> a.getUser().getId().equals(userId))
        .orElseThrow(
            () -> new IllegalArgumentException("Choose a direct assignment for this user."));
  }

  void expire(UUID userId, Map<?, ?> versions, UUID checker, Instant now) {
    versions.forEach(
        (key, version) -> {
          var row = requireOriginal(UUID.fromString(key.toString()), userId);
          if (!Long.toString(row.getVersion()).equals(version))
            throw new IllegalStateException("The assignment changed. Review it again.");
          if (row.getStartsAt().isBefore(now)) row.end(now);
          row.markDeleted(checker);
        });
  }
}
