package zw.ac.uz.emhare.coreidentity.authorization.infrastructure.persistence;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import zw.ac.uz.emhare.coreidentity.authorization.EffectiveGrantProjection;

/**
 * PostgreSQL read-side implementation kept separate from the JPA aggregate model. @author Tinashe K
 */
public class AuthorizationAssignmentRepositoryImpl implements AuthorizationAssignmentGrantQuery {

  private static final String EFFECTIVE_GRANTS_SQL =
      """
      SELECT assignment.id AS assignment_id,
             bundle.code AS role_code,
             capability.code AS capability_code,
             scope_slot.scope_type,
             CASE WHEN scope_slot.scope_type = 'INSTITUTION' THEN NULL
                  ELSE assignment.scope_bindings ->> scope_slot.slot_key END AS scope_reference
      FROM authorization_assignments assignment
      JOIN authorization_role_bundles bundle
        ON bundle.id = assignment.role_bundle_id
       AND bundle.deleted_at IS NULL
       AND bundle.status = 'PUBLISHED'
      JOIN authorization_role_versions role_version
        ON role_version.id = CASE
            WHEN assignment.version_policy = 'PINNED' THEN assignment.role_version_id
            ELSE bundle.current_published_version_id END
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
      WHERE assignment.deleted_at IS NULL
        AND assignment.status = 'ACTIVE'
        AND assignment.starts_at <= :asOf
        AND (assignment.ends_at IS NULL OR assignment.ends_at > :asOf)
        AND ((assignment.principal_type = 'USER' AND assignment.principal_reference = :userReference)
          OR (assignment.principal_type = 'GROUP' AND assignment.principal_reference IN (:groupReferences)))
      ORDER BY capability.code, bundle.code, assignment.id
      """;

  private final JdbcClient jdbcClient;

  public AuthorizationAssignmentRepositoryImpl(JdbcClient jdbcClient) {
    this.jdbcClient = jdbcClient;
  }

  @Override
  public List<EffectiveGrantProjection> findEffectiveGrants(
      String userReference, Set<String> groupReferences, Instant asOf) {
    Set<String> normalizedGroups =
        groupReferences == null || groupReferences.isEmpty()
            ? Set.of("__NO_KEYCLOAK_GROUP__")
            : Set.copyOf(groupReferences);
    return jdbcClient
        .sql(EFFECTIVE_GRANTS_SQL)
        .param("userReference", userReference)
        .param("groupReferences", normalizedGroups)
        .param("asOf", Timestamp.from(asOf))
        .query(
            (resultSet, rowNumber) ->
                new EffectiveGrantProjection(
                    resultSet.getObject("assignment_id", UUID.class),
                    resultSet.getString("role_code"),
                    resultSet.getString("capability_code"),
                    resultSet.getString("scope_type"),
                    resultSet.getString("scope_reference")))
        .list();
  }
}
