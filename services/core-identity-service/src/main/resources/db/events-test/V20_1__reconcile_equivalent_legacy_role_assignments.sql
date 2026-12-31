-- Author: Tinashe K
-- One-time Events TEST backfill. Preserve the original access and all prior decisions.
-- A matching role code alone does not establish equivalence (notably Admissions).
SET LOCAL lock_timeout = '5s';
LOCK TABLE users, user_role_assignments, roles, role_permissions, permissions,
    authorization_role_bundles, authorization_role_versions, authorization_role_scope_slots,
    authorization_role_version_grants, authorization_capabilities IN SHARE MODE;
LOCK TABLE authorization_assignments IN SHARE ROW EXCLUSIVE MODE;

CREATE TEMP TABLE equivalent_legacy_assignments ON COMMIT DROP AS
SELECT legacy.id, legacy.user_id, legacy.role_id, bundle.code, legacy.starts_at, legacy.ends_at,
       legacy.created_by_user_id, legacy.modified_by_user_id,
       jsonb_build_object(slot.slot_key, CASE slot.scope_type
           WHEN 'ACADEMIC_UNIT' THEN legacy.academic_unit_id::text
           ELSE slot.scope_type END) AS bindings
FROM user_role_assignments legacy
JOIN users account ON account.id = legacy.user_id AND account.status = 'ACTIVE'
    AND account.deleted_at IS NULL AND account.keycloak_user_id IS NOT NULL
JOIN roles role ON role.id = legacy.role_id AND role.deleted_at IS NULL AND role.is_system_managed
JOIN authorization_role_bundles bundle ON bundle.id = role.id AND bundle.code = role.code
    AND bundle.is_system_managed AND bundle.deleted_at IS NULL AND bundle.status = 'PUBLISHED'
JOIN authorization_role_versions published ON published.id = bundle.current_published_version_id
    AND published.role_bundle_id = bundle.id AND published.status = 'PUBLISHED' AND published.deleted_at IS NULL
JOIN authorization_role_scope_slots slot ON slot.role_version_id = published.id
    AND slot.deleted_at IS NULL AND slot.is_required
WHERE legacy.deleted_at IS NULL AND legacy.starts_at <= now()
  AND (legacy.ends_at IS NULL OR legacy.ends_at > now())
  AND ((role.scope = 'ACADEMIC_UNIT' AND legacy.academic_unit_id IS NOT NULL AND slot.scope_type = 'ACADEMIC_UNIT')
    OR (role.scope = 'SYSTEM' AND legacy.academic_unit_id IS NULL
        AND slot.scope_type = CASE WHEN role.code = 'APPLICANT' THEN 'SELF' ELSE 'INSTITUTION' END))
  AND NOT EXISTS (
      SELECT FROM authorization_role_scope_slots other
      WHERE other.role_version_id = published.id AND other.deleted_at IS NULL AND other.id <> slot.id)
  AND NOT EXISTS (
      SELECT FROM authorization_role_version_grants g
      WHERE g.role_version_id = published.id AND g.deleted_at IS NULL AND g.scope_slot_id <> slot.id)
  -- Compare both directions, including the empty Student permission set.
  AND ARRAY(SELECT DISTINCT p.code::text FROM role_permissions rp
            JOIN permissions p ON p.id = rp.permission_id AND p.deleted_at IS NULL
            WHERE rp.role_id = role.id AND rp.deleted_at IS NULL ORDER BY 1)
    = ARRAY(SELECT DISTINCT c.code::text FROM authorization_role_version_grants g
            JOIN authorization_capabilities c ON c.id = g.capability_id AND c.deleted_at IS NULL AND c.is_assignable
            WHERE g.role_version_id = published.id AND g.deleted_at IS NULL ORDER BY 1)
  -- Includes expired, rejected, deleted, pending and alternate SELF representations.
  AND NOT EXISTS (
      SELECT FROM authorization_assignments prior
      WHERE prior.id = legacy.id OR (prior.principal_type = 'USER'
          AND prior.principal_reference = legacy.user_id::text AND prior.role_bundle_id = role.id));

DO $$
DECLARE
    audit_revision integer;
BEGIN
    IF NOT EXISTS (SELECT FROM equivalent_legacy_assignments) THEN RETURN; END IF;

    INSERT INTO revinfo (revtstmp, service_name, reason)
    VALUES (floor(extract(epoch FROM clock_timestamp()) * 1000), 'core-identity-service',
            'Events TEST V20.1 equivalent legacy role assignments')
    RETURNING rev INTO audit_revision;

    WITH copied AS (
        INSERT INTO authorization_assignments (
            id, principal_type, principal_reference, role_bundle_id, version_policy, scope_bindings,
            starts_at, ends_at, status, requested_by_user_id, created_by_user_id, modified_by_user_id,
            created_at, updated_at, version)
        SELECT id, 'USER', user_id::text, role_id, 'FLOATING', bindings, starts_at, ends_at,
               'ACTIVE', coalesce(created_by_user_id, user_id), created_by_user_id, modified_by_user_id,
               now(), now(), 0
        FROM equivalent_legacy_assignments
        RETURNING *)
    INSERT INTO authorization_assignments_aud
    SELECT (jsonb_populate_record(NULL::authorization_assignments_aud,
            to_jsonb(copied) || jsonb_build_object('rev', audit_revision, 'revtype', 0))).*
    FROM copied;

    WITH changed AS (
        INSERT INTO authorization_permission_epochs AS epoch (
            id, principal_type, principal_reference, permission_epoch, created_at, updated_at, version)
        SELECT gen_random_uuid(), 'USER', user_id::text, count(*), now(), now(), 0
        FROM equivalent_legacy_assignments GROUP BY user_id
        ON CONFLICT (principal_type, principal_reference) DO UPDATE
            SET permission_epoch = epoch.permission_epoch + excluded.permission_epoch,
                updated_at = now(), version = epoch.version + 1
        RETURNING *)
    INSERT INTO authorization_permission_epochs_aud
    SELECT (jsonb_populate_record(NULL::authorization_permission_epochs_aud,
            to_jsonb(changed) || jsonb_build_object('rev', audit_revision, 'revtype',
            CASE WHEN changed.version = 0 THEN 0 ELSE 1 END))).*
    FROM changed;

    WITH queued AS (
        INSERT INTO authorization_keycloak_sync_outbox (
            id, aggregate_type, aggregate_id, action_code, payload, expected_checksum,
            status, attempt_count, next_attempt_at, created_at, updated_at, version)
        SELECT gen_random_uuid(), 'ASSIGNMENT', id, 'ASSIGN_CLIENT_ROLE',
               jsonb_build_object('principalType','USER','principalReference',user_id::text,'roleCode',code),
               encode(sha256(convert_to(id::text || ':ASSIGN_CLIENT_ROLE:ACTIVE','UTF8')), 'hex'),
               'PENDING', 0, now(), now(), now(), 0
        FROM equivalent_legacy_assignments
        RETURNING *)
    INSERT INTO authorization_keycloak_sync_outbox_aud
    SELECT (jsonb_populate_record(NULL::authorization_keycloak_sync_outbox_aud,
            to_jsonb(queued) || jsonb_build_object('rev', audit_revision, 'revtype', 0))).*
    FROM queued;
END $$;
