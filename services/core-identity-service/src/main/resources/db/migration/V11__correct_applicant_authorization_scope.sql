-- Author: Tinashe K
-- Applicant capabilities are self-service permissions and must never open an operational portal.

UPDATE authorization_role_scope_slots scope_slot
SET slot_key = 'self',
    scope_type = 'SELF',
    description = 'The applicant identity receiving this self-service role.',
    updated_at = now(),
    version = scope_slot.version + 1
FROM authorization_role_versions role_version
JOIN authorization_role_bundles role_bundle
  ON role_bundle.id = role_version.role_bundle_id
WHERE scope_slot.role_version_id = role_version.id
  AND role_bundle.code = 'APPLICANT'
  AND scope_slot.deleted_at IS NULL;

UPDATE authorization_assignments assignment
SET scope_bindings = jsonb_build_object('self', assignment.principal_reference),
    updated_at = now(),
    version = assignment.version + 1
FROM authorization_role_bundles role_bundle
WHERE role_bundle.id = assignment.role_bundle_id
  AND role_bundle.code = 'APPLICANT'
  AND assignment.principal_type = 'USER'
  AND assignment.deleted_at IS NULL;
