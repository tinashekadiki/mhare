-- Author: Tinashe K
-- Bundled staff roles. Each role holds every permission of its own area plus read-only access
-- to the areas it works alongside, so a role can do its job without a list of single grants.
--   * Existing roles get a new published version. Every grant of the current version is kept,
--     so nobody loses access; the bundle's permissions are added on the institution slot.
--   * Missing roles are created and published.
--   * Executive Viewer holds every read permission and nothing that changes data. Areas whose
--     pages are guarded by review or manage permissions (Admissions, Core users and roles,
--     student conversions and registrations) have no read-only permission yet, so it cannot
--     open them.
--   * Faculty Administrator gets ADMISSIONS_APPLICATION_REVIEW because Admissions has no
--     read-only permission; it covers the faculty's review actions as well as viewing.
-- Permissions are chosen by code pattern from the catalogue as it stands when this runs. Only
-- assignable, institution-scoped permissions are granted (self-service and academic-unit-only
-- permissions are left to their own roles). Assignments float, so holders get the new version.

-- V12 added the institution profile read permission to the classic catalogue only, after V10
-- copied that catalogue. Register it so governed roles can grant it.
INSERT INTO authorization_capabilities (
    id, code, service_code, name, description, risk_level, allowed_scope_types,
    manifest_version, is_assignable, registered_at, created_at, updated_at, version)
SELECT permission.id, permission.code, permission.category, permission.name,
       COALESCE(permission.description, permission.name), 'STANDARD', '["INSTITUTION"]'::jsonb,
       'core-identity-v16-bundles', true, now(), now(), now(), 0
  FROM permissions permission
 WHERE permission.code = 'CORE_INSTITUTION_READ' AND permission.deleted_at IS NULL
ON CONFLICT (code) DO NOTHING;

-- Its Keycloak permission role must exist before role composites reference it.
INSERT INTO authorization_keycloak_sync_outbox (
    id, aggregate_type, aggregate_id, action_code, payload, expected_checksum,
    status, attempt_count, next_attempt_at, created_at, updated_at, version)
SELECT gen_random_uuid(), 'PERMISSION', capability.id, 'UPSERT_PERMISSION_ROLE',
       jsonb_build_object('permissionCode', capability.code, 'name', capability.name,
                          'description', capability.description),
       md5('core-identity-v16-bundles:' || capability.code),
       'PENDING', 0, now() - interval '2 seconds', now(), now(), 0
  FROM authorization_capabilities capability
 WHERE capability.code = 'CORE_INSTITUTION_READ' AND capability.deleted_at IS NULL
ON CONFLICT (aggregate_type, aggregate_id, action_code, expected_checksum) DO NOTHING;

CREATE FUNCTION pg_temp.publish_bundled_staff_role(
    bundled_role_code text, bundled_role_name text, bundled_role_description text,
    permission_patterns text[])
RETURNS void LANGUAGE plpgsql AS $$
DECLARE
  bundle_id uuid;
  current_version_id uuid;
  next_version_number integer;
  next_version_id uuid := gen_random_uuid();
  bundle_created boolean := false;
  change_summary_text text;
BEGIN
  SELECT bundle.id, bundle.current_published_version_id
    INTO bundle_id, current_version_id
    FROM authorization_role_bundles bundle
   WHERE bundle.code = bundled_role_code AND bundle.deleted_at IS NULL;

  IF bundle_id IS NULL THEN
    bundle_id := gen_random_uuid();
    bundle_created := true;
    INSERT INTO authorization_role_bundles (
        id, code, name, description, status, is_system_managed,
        created_at, updated_at, version)
    VALUES (bundle_id, bundled_role_code, bundled_role_name, bundled_role_description,
            'PUBLISHED', false, now(), now(), 0);
  ELSE
    UPDATE authorization_role_bundles
       SET status = 'PUBLISHED', description = bundled_role_description,
           updated_at = now(), version = version + 1
     WHERE id = bundle_id;
  END IF;

  SELECT COALESCE(max(version_number), 0) + 1 INTO next_version_number
    FROM authorization_role_versions WHERE role_bundle_id = bundle_id;
  change_summary_text := CASE WHEN current_version_id IS NULL
      THEN 'Bundled staff role: its own area plus read access to related areas.'
      ELSE 'Bundled staff role: keeps every earlier grant and adds its area plus read access to related areas.'
  END;

  INSERT INTO authorization_role_versions (
      id, role_bundle_id, version_number, status, change_summary,
      submitted_at, approved_at, published_at, definition_checksum,
      created_at, updated_at, version)
  VALUES (next_version_id, bundle_id, next_version_number, 'PUBLISHED', change_summary_text,
          now(), now(), now(), md5(bundled_role_code || ':' || next_version_number),
          now(), now(), 0);

  -- Carry the current version's scope slots and grants forward unchanged.
  INSERT INTO authorization_role_scope_slots (
      id, role_version_id, slot_key, scope_type, is_required, description,
      created_at, updated_at, version)
  SELECT gen_random_uuid(), next_version_id, slot.slot_key, slot.scope_type, slot.is_required,
         slot.description, now(), now(), 0
    FROM authorization_role_scope_slots slot
   WHERE slot.role_version_id = current_version_id AND slot.deleted_at IS NULL;

  INSERT INTO authorization_role_scope_slots (
      id, role_version_id, slot_key, scope_type, is_required, description,
      created_at, updated_at, version)
  SELECT gen_random_uuid(), next_version_id, 'institution', 'INSTITUTION', true,
         'Single-institution scope.', now(), now(), 0
   WHERE NOT EXISTS (
       SELECT 1 FROM authorization_role_scope_slots slot
        WHERE slot.role_version_id = next_version_id AND slot.slot_key = 'institution');

  INSERT INTO authorization_role_version_grants (
      id, role_version_id, capability_id, scope_slot_id, created_at, updated_at, version)
  SELECT gen_random_uuid(), next_version_id, grant_record.capability_id, new_slot.id,
         now(), now(), 0
    FROM authorization_role_version_grants grant_record
    JOIN authorization_role_scope_slots old_slot ON old_slot.id = grant_record.scope_slot_id
    JOIN authorization_role_scope_slots new_slot
      ON new_slot.role_version_id = next_version_id AND new_slot.slot_key = old_slot.slot_key
   WHERE grant_record.role_version_id = current_version_id AND grant_record.deleted_at IS NULL
  ON CONFLICT (role_version_id, capability_id, scope_slot_id) DO NOTHING;

  -- Add the bundle's permissions on the institution slot.
  INSERT INTO authorization_role_version_grants (
      id, role_version_id, capability_id, scope_slot_id, created_at, updated_at, version)
  SELECT gen_random_uuid(), next_version_id, capability.id, institution_slot.id, now(), now(), 0
    FROM authorization_capabilities capability
    JOIN authorization_role_scope_slots institution_slot
      ON institution_slot.role_version_id = next_version_id
     AND institution_slot.slot_key = 'institution'
   WHERE capability.deleted_at IS NULL
     AND capability.is_assignable
     AND capability.allowed_scope_types ? 'INSTITUTION'
     AND capability.code LIKE ANY (permission_patterns)
  ON CONFLICT (role_version_id, capability_id, scope_slot_id) DO NOTHING;

  IF current_version_id IS NOT NULL THEN
    UPDATE authorization_role_versions
       SET status = 'SUPERSEDED', updated_at = now(), version = version + 1
     WHERE id = current_version_id;
  END IF;
  UPDATE authorization_role_bundles
     SET current_published_version_id = next_version_id, updated_at = now(), version = version + 1
   WHERE id = bundle_id;

  -- Keycloak projection: a new role first needs its client role, then its permission composites.
  IF bundle_created THEN
    INSERT INTO authorization_keycloak_sync_outbox (
        id, aggregate_type, aggregate_id, action_code, payload, expected_checksum,
        status, attempt_count, next_attempt_at, created_at, updated_at, version)
    VALUES (gen_random_uuid(), 'ROLE_BUNDLE', bundle_id, 'UPSERT_CLIENT_ROLE',
            jsonb_build_object('roleCode', bundled_role_code, 'roleName', bundled_role_name,
                               'description', bundled_role_description),
            md5(bundled_role_code || ':' || next_version_number),
            'PENDING', 0, now() - interval '1 second', now(), now(), 0)
    ON CONFLICT (aggregate_type, aggregate_id, action_code, expected_checksum) DO NOTHING;
  END IF;

  INSERT INTO authorization_keycloak_sync_outbox (
      id, aggregate_type, aggregate_id, action_code, payload, expected_checksum,
      status, attempt_count, next_attempt_at, created_at, updated_at, version)
  SELECT gen_random_uuid(), 'ROLE_BUNDLE', bundle_id, 'SET_ROLE_PERMISSIONS',
         jsonb_build_object('roleCode', bundled_role_code, 'permissionCodes', memberships.codes),
         md5(bundled_role_code || ':' || next_version_number),
         'PENDING', 0, now(), now(), now(), 0
    FROM (
      SELECT COALESCE(jsonb_agg(DISTINCT capability.code ORDER BY capability.code), '[]'::jsonb) AS codes
        FROM authorization_role_version_grants grant_record
        JOIN authorization_capabilities capability
          ON capability.id = grant_record.capability_id
         AND capability.is_assignable AND capability.deleted_at IS NULL
       WHERE grant_record.role_version_id = next_version_id AND grant_record.deleted_at IS NULL
    ) memberships
  ON CONFLICT (aggregate_type, aggregate_id, action_code, expected_checksum) DO NOTHING;
END;
$$;

SELECT pg_temp.publish_bundled_staff_role(
    'ADMISSIONS_OFFICER', 'Admissions Officer',
    'Runs admissions end to end, and can view applicant payments, the fee catalogue, documents, student profiles, communications and notifications.',
    ARRAY['ADMISSIONS\_%', 'FINANCE\_APPLICATION\_PAYMENT\_READ', 'FINANCE\_FEE\_CATALOGUE\_READ',
          'DOCUMENTS\_%\_READ', 'STUDENT\_RECORDS\_PROFILE\_READ', 'COMMUNICATIONS\_READ',
          'NOTIFICATIONS\_NOTIFICATION\_READ', 'CORE\_INSTITUTION\_READ']);

SELECT pg_temp.publish_bundled_staff_role(
    'FAD', 'Faculty Administrator',
    'Manages registration rules and the faculty part of admissions review, and can view academic setup, assessment results and student profiles.',
    ARRAY['ACADEMIC\_REGISTRATION\_RULE\_%', 'ADMISSIONS\_APPLICATION\_REVIEW',
          'ADMISSIONS\_ACADEMIC\_REVIEW\_RELEASE', 'ACADEMIC\_SETUP\_%\_READ',
          'ASSESSMENT\_RESULTS\_%\_READ', 'STUDENT\_RECORDS\_PROFILE\_READ', 'CORE\_INSTITUTION\_READ']);

SELECT pg_temp.publish_bundled_staff_role(
    'ACADEMIC_ADMIN', 'Academic Administrator',
    'Maintains academic setup and registration rules, and can view assessment, student records and exams.',
    ARRAY['ACADEMIC\_SETUP\_%', 'ACADEMIC\_REGISTRATION\_RULE\_%', 'ASSESSMENT\_RESULTS\_%\_READ',
          'STUDENT\_RECORDS\_%\_READ', 'EXAMS\_%\_READ', 'CORE\_INSTITUTION\_READ']);

SELECT pg_temp.publish_bundled_staff_role(
    'REGISTRY_OFFICER', 'Registry Officer',
    'Runs student records and registration, and can view student accounts and clearance, assessment results, exams and documents.',
    ARRAY['STUDENT\_RECORDS\_%', 'ACADEMIC\_REGISTRATION\_RULE\_READ',
          'FINANCE\_STUDENT\_ACCOUNT\_READ', 'FINANCE\_CLEARANCE\_POLICY\_READ',
          'ASSESSMENT\_RESULTS\_%\_READ', 'EXAMS\_%\_READ',
          'DOCUMENTS\_%\_READ', 'CORE\_INSTITUTION\_READ']);

SELECT pg_temp.publish_bundled_staff_role(
    'FINANCE_OFFICER', 'Finance Officer',
    'Runs finance, and can view student profiles and reports, applicant payments and documents.',
    ARRAY['FINANCE\_%', 'STUDENT\_RECORDS\_PROFILE\_READ', 'STUDENT\_RECORDS\_REPORT\_READ',
          'DOCUMENTS\_%\_READ', 'CORE\_INSTITUTION\_READ']);

SELECT pg_temp.publish_bundled_staff_role(
    'ASSESSMENT_OFFICER', 'Assessment Officer',
    'Runs teaching and assessment, and can view student profiles and exams.',
    ARRAY['ASSESSMENT\_RESULTS\_%', 'STUDENT\_RECORDS\_PROFILE\_READ', 'EXAMS\_%\_READ',
          'CORE\_INSTITUTION\_READ']);

SELECT pg_temp.publish_bundled_staff_role(
    'EXAMS_OFFICER', 'Exams Officer',
    'Runs exams and timetabling, and can view assessment and student profiles.',
    ARRAY['EXAMS\_%', 'ASSESSMENT\_RESULTS\_%\_READ',
          'STUDENT\_RECORDS\_PROFILE\_READ', 'CORE\_INSTITUTION\_READ']);

SELECT pg_temp.publish_bundled_staff_role(
    'STUDENT_SERVICES_OFFICER', 'Student Services Officer',
    'Runs accommodation and dining, and can view student profiles and student accounts.',
    ARRAY['ACCOMMODATION\_%', 'DINING\_%', 'STUDENT\_RECORDS\_PROFILE\_READ',
          'FINANCE\_STUDENT\_ACCOUNT\_READ', 'CORE\_INSTITUTION\_READ']);

SELECT pg_temp.publish_bundled_staff_role(
    'COMMUNICATIONS_OFFICER', 'Communications Officer',
    'Runs public communications, notifications and documents.',
    ARRAY['COMMUNICATIONS\_%', 'NOTIFICATIONS\_%', 'DOCUMENTS\_%', 'CORE\_INSTITUTION\_READ']);

SELECT pg_temp.publish_bundled_staff_role(
    'EXECUTIVE_VIEWER', 'Executive Viewer',
    'Read-only access to every area, including the audit log. Cannot change anything.',
    ARRAY['%\_READ']);

DROP FUNCTION pg_temp.publish_bundled_staff_role(text, text, text, text[]);
