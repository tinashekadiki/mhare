-- Author: Tinashe K
-- ADR-0023 cut-over for Finance: every Finance endpoint now requires its own assignable permission
-- instead of the fixed Keycloak realm roles. This migration keeps today's access unchanged:
--   1. registers the Finance permission codes so they can be granted immediately (Finance's own
--      manifest refreshes names and descriptions when it starts);
--   2. publishes a new version of each system role that previously reached Finance through a realm
--      role, adding exactly the permissions it used to have;
--   3. gives users who only hold classic role assignments the matching governed assignment, so the
--      administrator manages everyone in "Roles and access".
-- New grants beyond today's access (for example fee structures for Admissions officers) are made by
-- the system administrator in "Roles and access", not here.

INSERT INTO authorization_capabilities (
    id, code, service_code, name, description, risk_level, allowed_scope_types,
    manifest_version, is_assignable, registered_at, created_at, updated_at,
    created_by_user_id, modified_by_user_id, deleted_at, deleted_by_user_id, version)
SELECT gen_random_uuid(), permission.code, 'FINANCE', permission.name, permission.name,
       permission.risk, '["INSTITUTION"]'::jsonb, 'core-identity-v13-cutover', true,
       now(), now(), now(), NULL, NULL, NULL, NULL, 0
FROM (VALUES
    ('FINANCE_FEE_STRUCTURE_READ', 'View fee structures', 'STANDARD'),
    ('FINANCE_FEE_STRUCTURE_CREATE', 'Create fee structures', 'ELEVATED'),
    ('FINANCE_FEE_STRUCTURE_APPROVE', 'Activate or retire fee structures', 'CRITICAL'),
    ('FINANCE_FEE_CATALOGUE_READ', 'View fee definitions and prices', 'STANDARD'),
    ('FINANCE_FEE_CATALOGUE_CREATE', 'Create fee definitions', 'ELEVATED'),
    ('FINANCE_FEE_CATALOGUE_APPROVE', 'Activate or retire fee definitions', 'CRITICAL'),
    ('FINANCE_FEE_PRICE_CREATE', 'Create fee prices', 'ELEVATED'),
    ('FINANCE_FEE_PRICE_RATE', 'Apply exchange rates to fee prices', 'ELEVATED'),
    ('FINANCE_FEE_PRICE_APPROVE', 'Approve or retire fee prices', 'CRITICAL'),
    ('FINANCE_STUDENT_DISCOUNT_READ', 'View student discounts', 'STANDARD'),
    ('FINANCE_STUDENT_DISCOUNT_CREATE', 'Create student discounts', 'ELEVATED'),
    ('FINANCE_STUDENT_DISCOUNT_APPROVE', 'Activate or retire student discounts', 'CRITICAL'),
    ('FINANCE_COLLECTIONS_READ', 'View collections', 'STANDARD'),
    ('FINANCE_STUDENT_ACCOUNT_READ', 'View student accounts and statements', 'STANDARD'),
    ('FINANCE_EXCHANGE_RATE_CREATE', 'Capture exchange rates', 'ELEVATED'),
    ('FINANCE_EXCHANGE_RATE_APPROVE', 'Approve or retire exchange rates', 'CRITICAL'),
    ('FINANCE_PAYMENT_CAPTURE', 'Capture payments', 'ELEVATED'),
    ('FINANCE_PAYMENT_APPLY_RATE', 'Apply exchange rates to payments', 'ELEVATED'),
    ('FINANCE_PAYMENT_RECONCILE', 'Reconcile or reject payments', 'CRITICAL'),
    ('FINANCE_PAYMENT_SUSPENSE_RESOLVE', 'Resolve suspense payments', 'CRITICAL'),
    ('FINANCE_PAYMENT_ALLOCATE', 'Allocate payments to charges', 'ELEVATED'),
    ('FINANCE_PAYMENT_ALLOCATION_REVERSE', 'Reverse payment allocations', 'CRITICAL'),
    ('FINANCE_PAYMENT_REVERSE', 'Reverse payments', 'CRITICAL'),
    ('FINANCE_CREDIT_NOTE_CREATE', 'Create credit notes', 'ELEVATED'),
    ('FINANCE_CREDIT_NOTE_POST', 'Post credit notes', 'CRITICAL'),
    ('FINANCE_BILLING_READ', 'View billing', 'STANDARD'),
    ('FINANCE_BILLING_EVENT_CREATE', 'Create billing events', 'ELEVATED'),
    ('FINANCE_BILLING_EVENT_APPROVE', 'Approve or reject billing events', 'CRITICAL'),
    ('FINANCE_INVOICE_POST', 'Post invoices', 'CRITICAL'),
    ('FINANCE_BILLING_POLICY_CREATE', 'Create billing policies', 'ELEVATED'),
    ('FINANCE_BILLING_POLICY_APPROVE', 'Activate or retire billing policies', 'CRITICAL'),
    ('FINANCE_CLEARANCE_POLICY_READ', 'Read clearance policies', 'STANDARD'),
    ('FINANCE_CLEARANCE_POLICY_MANAGE', 'Manage clearance policies', 'ELEVATED'),
    ('FINANCE_CLEARANCE_POLICY_APPROVE', 'Approve clearance policies', 'CRITICAL'),
    ('FINANCE_APPLICATION_PAYMENT_READ', 'View applicant payment references', 'STANDARD'),
    ('FINANCE_APPLICATION_PAYMENT_CONFIRM', 'Confirm reconciled applicant payments', 'CRITICAL')
) AS permission(code, name, risk)
ON CONFLICT (code) DO NOTHING;

-- Publishes the next version of a system role: same scope slots and grants as today, plus the
-- listed permissions on its institution slot. The previous version is superseded, not changed.
CREATE FUNCTION pg_temp.publish_role_with_permissions(role_code text, added_codes text[], summary text)
RETURNS void LANGUAGE plpgsql AS $$
DECLARE
  bundle_id uuid;
  current_id uuid;
  next_number integer;
  next_id uuid := gen_random_uuid();
BEGIN
  SELECT bundle.id, bundle.current_published_version_id
    INTO bundle_id, current_id
    FROM authorization_role_bundles bundle
   WHERE bundle.code = role_code AND bundle.deleted_at IS NULL;
  IF bundle_id IS NULL OR current_id IS NULL THEN
    RETURN;
  END IF;
  SELECT max(version_number) + 1 INTO next_number
    FROM authorization_role_versions WHERE role_bundle_id = bundle_id;

  INSERT INTO authorization_role_versions (
      id, role_bundle_id, version_number, status, change_summary,
      submitted_at, approved_at, published_at, definition_checksum,
      created_at, updated_at, version)
  VALUES (next_id, bundle_id, next_number, 'PUBLISHED', summary,
          now(), now(), now(), md5(role_code || ':' || next_number), now(), now(), 0);

  INSERT INTO authorization_role_scope_slots (
      id, role_version_id, slot_key, scope_type, is_required, description,
      created_at, updated_at, version)
  SELECT gen_random_uuid(), next_id, slot.slot_key, slot.scope_type, slot.is_required,
         slot.description, now(), now(), 0
    FROM authorization_role_scope_slots slot
   WHERE slot.role_version_id = current_id AND slot.deleted_at IS NULL;

  INSERT INTO authorization_role_scope_slots (
      id, role_version_id, slot_key, scope_type, is_required, description,
      created_at, updated_at, version)
  SELECT gen_random_uuid(), next_id, 'institution', 'INSTITUTION', true,
         'Single-institution scope.', now(), now(), 0
   WHERE NOT EXISTS (
       SELECT 1 FROM authorization_role_scope_slots slot
        WHERE slot.role_version_id = next_id AND slot.slot_key = 'institution');

  INSERT INTO authorization_role_version_grants (
      id, role_version_id, capability_id, scope_slot_id, created_at, updated_at, version)
  SELECT gen_random_uuid(), next_id, grant_record.capability_id, new_slot.id, now(), now(), 0
    FROM authorization_role_version_grants grant_record
    JOIN authorization_role_scope_slots old_slot ON old_slot.id = grant_record.scope_slot_id
    JOIN authorization_role_scope_slots new_slot
      ON new_slot.role_version_id = next_id AND new_slot.slot_key = old_slot.slot_key
   WHERE grant_record.role_version_id = current_id AND grant_record.deleted_at IS NULL;

  INSERT INTO authorization_role_version_grants (
      id, role_version_id, capability_id, scope_slot_id, created_at, updated_at, version)
  SELECT gen_random_uuid(), next_id, capability.id, slot.id, now(), now(), 0
    FROM authorization_capabilities capability
    JOIN authorization_role_scope_slots slot
      ON slot.role_version_id = next_id AND slot.slot_key = 'institution'
   WHERE capability.code = ANY (added_codes)
  ON CONFLICT (role_version_id, capability_id, scope_slot_id) DO NOTHING;

  UPDATE authorization_role_versions
     SET status = 'SUPERSEDED', updated_at = now(), version = version + 1
   WHERE id = current_id;
  UPDATE authorization_role_bundles
     SET current_published_version_id = next_id, updated_at = now(), version = version + 1
   WHERE id = bundle_id;
END;
$$;

SELECT pg_temp.publish_role_with_permissions(
    'FINANCE_OFFICER',
    ARRAY(SELECT code FROM authorization_capabilities
           WHERE service_code = 'FINANCE' AND deleted_at IS NULL),
    'ADR-0023: Finance endpoints now use method permissions; keeps every Finance duty this role had.');

SELECT pg_temp.publish_role_with_permissions(
    'SYSTEM_ADMIN',
    ARRAY(SELECT code FROM authorization_capabilities
           WHERE service_code = 'FINANCE' AND deleted_at IS NULL),
    'ADR-0023: Finance endpoints now use method permissions; keeps full Finance access.');

SELECT pg_temp.publish_role_with_permissions(
    'ADMISSIONS_OFFICER',
    ARRAY['FINANCE_APPLICATION_PAYMENT_READ'],
    'ADR-0023: keeps the applicant payment-reference lookups Admissions officers already had.');

-- Users with only classic role assignments get the equivalent governed assignment, so access is
-- managed in one place.
INSERT INTO authorization_assignments (
    id, principal_type, principal_reference, role_bundle_id, role_version_id,
    version_policy, scope_bindings, starts_at, ends_at, status,
    requested_by_user_id, approved_by_user_id, approved_at,
    created_at, updated_at, created_by_user_id, modified_by_user_id,
    deleted_at, deleted_by_user_id, version)
SELECT gen_random_uuid(), 'USER', classic.user_id::text, classic.role_id, NULL, 'FLOATING',
       CASE WHEN classic.academic_unit_id IS NULL
            THEN jsonb_build_object('institution', 'INSTITUTION')
            ELSE jsonb_build_object('academic_unit', classic.academic_unit_id::text) END,
       classic.starts_at, classic.ends_at, 'ACTIVE',
       COALESCE(classic.created_by_user_id, classic.user_id), classic.created_by_user_id, now(),
       now(), now(), classic.created_by_user_id, NULL, NULL, NULL, 0
  FROM user_role_assignments classic
  JOIN authorization_role_bundles bundle ON bundle.id = classic.role_id
 WHERE classic.deleted_at IS NULL
   AND (classic.ends_at IS NULL OR classic.ends_at > now())
   AND NOT EXISTS (
       SELECT 1 FROM authorization_assignments governed
        WHERE governed.principal_type = 'USER'
          AND governed.principal_reference = classic.user_id::text
          AND governed.role_bundle_id = classic.role_id
          AND governed.deleted_at IS NULL
          AND governed.status = 'ACTIVE');

DROP FUNCTION pg_temp.publish_role_with_permissions(text, text[], text);
