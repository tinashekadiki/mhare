-- Author: Tinashe K
-- Run on Core Identity before and after the TEST release. No account identifiers are printed.
BEGIN ISOLATION LEVEL REPEATABLE READ READ ONLY;
SELECT count(*) AS accounts, md5(string_agg(id::text || status, '' ORDER BY id)) AS account_states FROM users;
SELECT count(*) AS legacy_records, md5(string_agg(to_jsonb(l)::text, '' ORDER BY id)) AS legacy_records_digest
FROM user_role_assignments l;

-- Direct grants only. Normalise the legacy applicant role to its self-service scope.
WITH rights AS (
    SELECT l.user_id, p.code,
           coalesce(l.academic_unit_id::text,
                    CASE WHEN r.code = 'APPLICANT' THEN 'SELF' ELSE 'INSTITUTION' END) AS scope
    FROM user_role_assignments l
    JOIN roles r ON r.id = l.role_id
    JOIN role_permissions rp ON rp.role_id = r.id AND rp.deleted_at IS NULL
    JOIN permissions p ON p.id = rp.permission_id AND p.deleted_at IS NULL
    WHERE l.deleted_at IS NULL AND l.starts_at <= now() AND (l.ends_at IS NULL OR l.ends_at > now())
    UNION
    SELECT a.principal_reference::uuid, c.code,
           CASE WHEN s.scope_type = 'ACADEMIC_UNIT' THEN a.scope_bindings ->> s.slot_key ELSE s.scope_type END
    FROM authorization_assignments a
    JOIN authorization_role_bundles b ON b.id = a.role_bundle_id AND b.deleted_at IS NULL AND b.status = 'PUBLISHED'
    JOIN authorization_role_versions v ON v.id = coalesce(a.role_version_id, b.current_published_version_id)
        AND v.status = 'PUBLISHED' AND v.deleted_at IS NULL
    JOIN authorization_role_version_grants g ON g.role_version_id = v.id AND g.deleted_at IS NULL
    JOIN authorization_capabilities c ON c.id = g.capability_id AND c.deleted_at IS NULL AND c.is_assignable
    JOIN authorization_role_scope_slots s ON s.id = g.scope_slot_id AND s.deleted_at IS NULL
    WHERE a.principal_type = 'USER' AND a.deleted_at IS NULL AND a.status = 'ACTIVE'
      AND a.starts_at <= now() AND (a.ends_at IS NULL OR a.ends_at > now())
)
SELECT count(*) AS scoped_permissions, count(DISTINCT user_id) AS active_users,
       md5(string_agg(to_jsonb(rights)::text, '' ORDER BY user_id, code, scope)) AS permission_digest
FROM rights JOIN users u ON u.id = user_id WHERE u.status = 'ACTIVE' AND u.deleted_at IS NULL;

WITH migrated AS (
    SELECT h.id FROM authorization_assignments_aud h JOIN revinfo r ON r.rev = h.rev
    WHERE r.reason = 'Events TEST V20.1 equivalent legacy role assignments' AND h.revtype = 0
)
SELECT count(*) AS previous_dynamic, md5(string_agg(to_jsonb(a)::text, '' ORDER BY a.id)) AS previous_digest
FROM authorization_assignments a WHERE NOT EXISTS (SELECT FROM migrated WHERE migrated.id = a.id);

SELECT e.payload ->> 'roleCode' AS role_code, e.status, count(*) AS projections
FROM authorization_keycloak_sync_outbox e
JOIN authorization_assignments_aud h ON h.id = e.aggregate_id AND h.revtype = 0
JOIN revinfo r ON r.rev = h.rev AND r.reason = 'Events TEST V20.1 equivalent legacy role assignments'
WHERE e.aggregate_type = 'ASSIGNMENT' AND e.action_code = 'ASSIGN_CLIENT_ROLE'
GROUP BY 1, 2 ORDER BY 1, 2;

SELECT r.code, count(*) AS current_legacy,
       count(*) FILTER (WHERE EXISTS (
           SELECT FROM authorization_assignments a
           WHERE a.principal_type = 'USER' AND a.principal_reference = l.user_id::text
             AND a.role_bundle_id = r.id AND a.deleted_at IS NULL AND a.status = 'ACTIVE'
             AND a.starts_at <= now() AND (a.ends_at IS NULL OR a.ends_at > now())
             AND CASE WHEN l.academic_unit_id IS NOT NULL
                      THEN a.scope_bindings ->> 'academic_unit' = l.academic_unit_id::text
                      WHEN r.code = 'APPLICANT' THEN a.scope_bindings ->> 'self' IN ('SELF', l.user_id::text)
                      ELSE a.scope_bindings ->> 'institution' = 'INSTITUTION' END
       )) AS with_current_dynamic
FROM user_role_assignments l
JOIN roles r ON r.id = l.role_id
JOIN users u ON u.id = l.user_id AND u.status = 'ACTIVE' AND u.deleted_at IS NULL
WHERE l.deleted_at IS NULL AND l.starts_at <= now() AND (l.ends_at IS NULL OR l.ends_at > now())
GROUP BY r.code ORDER BY r.code;
COMMIT;
