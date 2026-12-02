-- Author: Tinashe K
-- Previously published versions predate the composite projection event. Replay only
-- the active capability grants Core includes in its cross-service permission map.
INSERT INTO authorization_keycloak_sync_outbox (
    id, aggregate_type, aggregate_id, action_code, payload, expected_checksum,
    status, attempt_count, next_attempt_at, created_at, updated_at, version)
SELECT gen_random_uuid(), 'ROLE_BUNDLE', bundle.id, 'SET_ROLE_PERMISSIONS',
       jsonb_build_object('roleCode', bundle.code, 'permissionCodes', memberships.codes),
       COALESCE(published.definition_checksum, md5(published.id::text)),
       'PENDING', 0, now(), now(), now(), 0
FROM authorization_role_bundles bundle
JOIN authorization_role_versions published
  ON published.id = bundle.current_published_version_id
 AND published.status = 'PUBLISHED' AND published.deleted_at IS NULL
CROSS JOIN LATERAL (
    SELECT COALESCE(jsonb_agg(DISTINCT capability.code ORDER BY capability.code), '[]'::jsonb) AS codes
    FROM authorization_role_version_grants grant_record
    JOIN authorization_capabilities capability
      ON capability.id = grant_record.capability_id
     AND capability.is_assignable AND capability.deleted_at IS NULL
    JOIN authorization_role_scope_slots slot
      ON slot.id = grant_record.scope_slot_id AND slot.deleted_at IS NULL
    WHERE grant_record.role_version_id = published.id AND grant_record.deleted_at IS NULL
) memberships
WHERE bundle.status = 'PUBLISHED' AND bundle.deleted_at IS NULL
ON CONFLICT (aggregate_type, aggregate_id, action_code, expected_checksum) DO NOTHING;
