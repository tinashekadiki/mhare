-- Author: Tinashe K
-- Governed semantic-capability roles, scoped assignments, approvals, and Keycloak projection.

INSERT INTO permissions (
    id, code, name, category, description, created_at, updated_at,
    created_by_user_id, modified_by_user_id, deleted_at, deleted_by_user_id, version)
VALUES
    ('20000000-0000-4000-8000-000000000090', 'CORE_AUTHORIZATION_ROLE_MANAGE', 'Manage governed roles', 'CORE', 'Create role bundles and submit immutable versions for approval.', now(), now(), NULL, NULL, NULL, NULL, 0),
    ('20000000-0000-4000-8000-000000000091', 'CORE_AUTHORIZATION_ASSIGN', 'Assign governed roles', 'CORE', 'Request scoped user and Keycloak-group role assignments.', now(), now(), NULL, NULL, NULL, NULL, 0),
    ('20000000-0000-4000-8000-000000000092', 'CORE_AUTHORIZATION_APPROVE', 'Approve authorization changes', 'CORE', 'Approve or reject role publication and assignment requests made by another administrator.', now(), now(), NULL, NULL, NULL, NULL, 0),
    ('20000000-0000-4000-8000-000000000093', 'CORE_AUTHORIZATION_SYNC', 'Manage authorization synchronization', 'CORE', 'Inspect and retry the Keycloak authorization projection.', now(), now(), NULL, NULL, NULL, NULL, 0)
ON CONFLICT (code) DO NOTHING;

INSERT INTO role_permissions (
    id, role_id, permission_id, created_at, updated_at,
    created_by_user_id, modified_by_user_id, deleted_at, deleted_by_user_id, version)
SELECT gen_random_uuid(), '10000000-0000-4000-8000-000000000001', permission.id,
       now(), now(), NULL, NULL, NULL, NULL, 0
FROM permissions permission
WHERE permission.code IN (
    'CORE_AUTHORIZATION_ROLE_MANAGE',
    'CORE_AUTHORIZATION_ASSIGN',
    'CORE_AUTHORIZATION_APPROVE',
    'CORE_AUTHORIZATION_SYNC')
  AND NOT EXISTS (
      SELECT 1
      FROM role_permissions existing
      WHERE existing.role_id = '10000000-0000-4000-8000-000000000001'
        AND existing.permission_id = permission.id
        AND existing.deleted_at IS NULL);

CREATE TABLE authorization_capabilities (
    id uuid PRIMARY KEY,
    code varchar(160) NOT NULL,
    service_code varchar(80) NOT NULL,
    name varchar(180) NOT NULL,
    description varchar(1000) NOT NULL,
    risk_level varchar(20) NOT NULL,
    allowed_scope_types jsonb NOT NULL,
    manifest_version varchar(80) NOT NULL,
    is_assignable boolean NOT NULL DEFAULT true,
    registered_at timestamptz NOT NULL,
    created_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL,
    created_by_user_id uuid,
    modified_by_user_id uuid,
    deleted_at timestamptz,
    deleted_by_user_id uuid,
    version bigint NOT NULL,
    CONSTRAINT uk_authorization_capabilities_code UNIQUE (code),
    CONSTRAINT ck_authorization_capabilities_risk CHECK (risk_level IN ('STANDARD', 'ELEVATED', 'CRITICAL')),
    CONSTRAINT ck_authorization_capabilities_scopes_array CHECK (jsonb_typeof(allowed_scope_types) = 'array')
);

CREATE TABLE authorization_capabilities_aud (
    id uuid NOT NULL,
    rev integer NOT NULL,
    revtype smallint,
    code varchar(160),
    service_code varchar(80),
    name varchar(180),
    description varchar(1000),
    risk_level varchar(20),
    allowed_scope_types jsonb,
    manifest_version varchar(80),
    is_assignable boolean,
    registered_at timestamptz,
    created_at timestamptz,
    updated_at timestamptz,
    created_by_user_id uuid,
    modified_by_user_id uuid,
    deleted_at timestamptz,
    deleted_by_user_id uuid,
    version bigint,
    PRIMARY KEY (id, rev),
    CONSTRAINT fk_authorization_capabilities_aud_rev FOREIGN KEY (rev) REFERENCES revinfo (rev)
);

CREATE TABLE authorization_role_bundles (
    id uuid PRIMARY KEY,
    code varchar(100) NOT NULL,
    name varchar(180) NOT NULL,
    description varchar(1000),
    status varchar(30) NOT NULL,
    is_system_managed boolean NOT NULL DEFAULT false,
    current_published_version_id uuid,
    created_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL,
    created_by_user_id uuid,
    modified_by_user_id uuid,
    deleted_at timestamptz,
    deleted_by_user_id uuid,
    version bigint NOT NULL,
    CONSTRAINT uk_authorization_role_bundles_code UNIQUE (code),
    CONSTRAINT ck_authorization_role_bundles_status CHECK (status IN ('DRAFT', 'PUBLISHED', 'RETIRED'))
);

CREATE TABLE authorization_role_bundles_aud (
    id uuid NOT NULL,
    rev integer NOT NULL,
    revtype smallint,
    code varchar(100),
    name varchar(180),
    description varchar(1000),
    status varchar(30),
    is_system_managed boolean,
    current_published_version_id uuid,
    created_at timestamptz,
    updated_at timestamptz,
    created_by_user_id uuid,
    modified_by_user_id uuid,
    deleted_at timestamptz,
    deleted_by_user_id uuid,
    version bigint,
    PRIMARY KEY (id, rev),
    CONSTRAINT fk_authorization_role_bundles_aud_rev FOREIGN KEY (rev) REFERENCES revinfo (rev)
);

CREATE TABLE authorization_role_versions (
    id uuid PRIMARY KEY,
    role_bundle_id uuid NOT NULL,
    version_number integer NOT NULL,
    status varchar(30) NOT NULL,
    change_summary varchar(1000) NOT NULL,
    submitted_by_user_id uuid,
    submitted_at timestamptz,
    approved_by_user_id uuid,
    approved_at timestamptz,
    published_at timestamptz,
    definition_checksum varchar(128),
    created_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL,
    created_by_user_id uuid,
    modified_by_user_id uuid,
    deleted_at timestamptz,
    deleted_by_user_id uuid,
    version bigint NOT NULL,
    CONSTRAINT fk_authorization_role_versions_bundle FOREIGN KEY (role_bundle_id) REFERENCES authorization_role_bundles (id),
    CONSTRAINT uk_authorization_role_versions_number UNIQUE (role_bundle_id, version_number),
    CONSTRAINT ck_authorization_role_versions_status CHECK (status IN ('DRAFT', 'PENDING_APPROVAL', 'APPROVED', 'PUBLISHED', 'SUPERSEDED', 'REJECTED')),
    CONSTRAINT ck_authorization_role_versions_number CHECK (version_number > 0)
);

ALTER TABLE authorization_role_bundles
    ADD CONSTRAINT fk_authorization_role_bundles_current_version
    FOREIGN KEY (current_published_version_id) REFERENCES authorization_role_versions (id);

CREATE TABLE authorization_role_versions_aud (
    id uuid NOT NULL,
    rev integer NOT NULL,
    revtype smallint,
    role_bundle_id uuid,
    version_number integer,
    status varchar(30),
    change_summary varchar(1000),
    submitted_by_user_id uuid,
    submitted_at timestamptz,
    approved_by_user_id uuid,
    approved_at timestamptz,
    published_at timestamptz,
    definition_checksum varchar(128),
    created_at timestamptz,
    updated_at timestamptz,
    created_by_user_id uuid,
    modified_by_user_id uuid,
    deleted_at timestamptz,
    deleted_by_user_id uuid,
    version bigint,
    PRIMARY KEY (id, rev),
    CONSTRAINT fk_authorization_role_versions_aud_rev FOREIGN KEY (rev) REFERENCES revinfo (rev)
);

CREATE TABLE authorization_role_scope_slots (
    id uuid PRIMARY KEY,
    role_version_id uuid NOT NULL,
    slot_key varchar(80) NOT NULL,
    scope_type varchar(30) NOT NULL,
    is_required boolean NOT NULL,
    description varchar(500),
    created_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL,
    created_by_user_id uuid,
    modified_by_user_id uuid,
    deleted_at timestamptz,
    deleted_by_user_id uuid,
    version bigint NOT NULL,
    CONSTRAINT fk_authorization_role_scope_slots_version FOREIGN KEY (role_version_id) REFERENCES authorization_role_versions (id),
    CONSTRAINT uk_authorization_role_scope_slots_key UNIQUE (role_version_id, slot_key),
    CONSTRAINT ck_authorization_role_scope_slots_type CHECK (scope_type IN ('INSTITUTION', 'ACADEMIC_UNIT', 'SELF'))
);

CREATE TABLE authorization_role_scope_slots_aud (
    id uuid NOT NULL,
    rev integer NOT NULL,
    revtype smallint,
    role_version_id uuid,
    slot_key varchar(80),
    scope_type varchar(30),
    is_required boolean,
    description varchar(500),
    created_at timestamptz,
    updated_at timestamptz,
    created_by_user_id uuid,
    modified_by_user_id uuid,
    deleted_at timestamptz,
    deleted_by_user_id uuid,
    version bigint,
    PRIMARY KEY (id, rev),
    CONSTRAINT fk_authorization_role_scope_slots_aud_rev FOREIGN KEY (rev) REFERENCES revinfo (rev)
);

CREATE TABLE authorization_role_version_grants (
    id uuid PRIMARY KEY,
    role_version_id uuid NOT NULL,
    capability_id uuid NOT NULL,
    scope_slot_id uuid NOT NULL,
    created_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL,
    created_by_user_id uuid,
    modified_by_user_id uuid,
    deleted_at timestamptz,
    deleted_by_user_id uuid,
    version bigint NOT NULL,
    CONSTRAINT fk_authorization_role_grants_version FOREIGN KEY (role_version_id) REFERENCES authorization_role_versions (id),
    CONSTRAINT fk_authorization_role_grants_capability FOREIGN KEY (capability_id) REFERENCES authorization_capabilities (id),
    CONSTRAINT fk_authorization_role_grants_slot FOREIGN KEY (scope_slot_id) REFERENCES authorization_role_scope_slots (id),
    CONSTRAINT uk_authorization_role_grants UNIQUE (role_version_id, capability_id, scope_slot_id)
);

CREATE TABLE authorization_role_version_grants_aud (
    id uuid NOT NULL,
    rev integer NOT NULL,
    revtype smallint,
    role_version_id uuid,
    capability_id uuid,
    scope_slot_id uuid,
    created_at timestamptz,
    updated_at timestamptz,
    created_by_user_id uuid,
    modified_by_user_id uuid,
    deleted_at timestamptz,
    deleted_by_user_id uuid,
    version bigint,
    PRIMARY KEY (id, rev),
    CONSTRAINT fk_authorization_role_grants_aud_rev FOREIGN KEY (rev) REFERENCES revinfo (rev)
);

CREATE TABLE authorization_assignments (
    id uuid PRIMARY KEY,
    principal_type varchar(20) NOT NULL,
    principal_reference varchar(200) NOT NULL,
    role_bundle_id uuid NOT NULL,
    role_version_id uuid,
    version_policy varchar(20) NOT NULL,
    scope_bindings jsonb NOT NULL,
    starts_at timestamptz NOT NULL,
    ends_at timestamptz,
    status varchar(30) NOT NULL,
    requested_by_user_id uuid NOT NULL,
    approved_by_user_id uuid,
    approved_at timestamptz,
    revoked_by_user_id uuid,
    revoked_at timestamptz,
    created_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL,
    created_by_user_id uuid,
    modified_by_user_id uuid,
    deleted_at timestamptz,
    deleted_by_user_id uuid,
    version bigint NOT NULL,
    CONSTRAINT fk_authorization_assignments_bundle FOREIGN KEY (role_bundle_id) REFERENCES authorization_role_bundles (id),
    CONSTRAINT fk_authorization_assignments_version FOREIGN KEY (role_version_id) REFERENCES authorization_role_versions (id),
    CONSTRAINT ck_authorization_assignments_principal CHECK (principal_type IN ('USER', 'GROUP')),
    CONSTRAINT ck_authorization_assignments_policy CHECK (version_policy IN ('FLOATING', 'PINNED')),
    CONSTRAINT ck_authorization_assignments_status CHECK (status IN ('PENDING_APPROVAL', 'ACTIVE', 'REJECTED', 'REVOKED')),
    CONSTRAINT ck_authorization_assignments_bindings_object CHECK (jsonb_typeof(scope_bindings) = 'object'),
    CONSTRAINT ck_authorization_assignments_period CHECK (ends_at IS NULL OR ends_at > starts_at),
    CONSTRAINT ck_authorization_assignments_pinned_version CHECK (
        (version_policy = 'PINNED' AND role_version_id IS NOT NULL)
        OR (version_policy = 'FLOATING' AND role_version_id IS NULL))
);

CREATE UNIQUE INDEX uk_authorization_assignments_active
    ON authorization_assignments (principal_type, principal_reference, role_bundle_id, scope_bindings)
    WHERE deleted_at IS NULL AND status IN ('PENDING_APPROVAL', 'ACTIVE');

CREATE INDEX ix_authorization_assignments_principal
    ON authorization_assignments (principal_type, principal_reference, status, starts_at, ends_at)
    WHERE deleted_at IS NULL;

CREATE TABLE authorization_assignments_aud (
    id uuid NOT NULL,
    rev integer NOT NULL,
    revtype smallint,
    principal_type varchar(20),
    principal_reference varchar(200),
    role_bundle_id uuid,
    role_version_id uuid,
    version_policy varchar(20),
    scope_bindings jsonb,
    starts_at timestamptz,
    ends_at timestamptz,
    status varchar(30),
    requested_by_user_id uuid,
    approved_by_user_id uuid,
    approved_at timestamptz,
    revoked_by_user_id uuid,
    revoked_at timestamptz,
    created_at timestamptz,
    updated_at timestamptz,
    created_by_user_id uuid,
    modified_by_user_id uuid,
    deleted_at timestamptz,
    deleted_by_user_id uuid,
    version bigint,
    PRIMARY KEY (id, rev),
    CONSTRAINT fk_authorization_assignments_aud_rev FOREIGN KEY (rev) REFERENCES revinfo (rev)
);

CREATE TABLE authorization_approval_requests (
    id uuid PRIMARY KEY,
    target_type varchar(40) NOT NULL,
    target_id uuid NOT NULL,
    action_code varchar(60) NOT NULL,
    status varchar(30) NOT NULL,
    requested_by_user_id uuid NOT NULL,
    requested_at timestamptz NOT NULL,
    decided_by_user_id uuid,
    decided_at timestamptz,
    decision_comment varchar(1000),
    request_snapshot jsonb NOT NULL,
    created_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL,
    created_by_user_id uuid,
    modified_by_user_id uuid,
    deleted_at timestamptz,
    deleted_by_user_id uuid,
    version bigint NOT NULL,
    CONSTRAINT ck_authorization_approval_target CHECK (target_type IN ('ROLE_VERSION', 'ASSIGNMENT', 'REVOCATION')),
    CONSTRAINT ck_authorization_approval_status CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED')),
    CONSTRAINT ck_authorization_approval_snapshot_object CHECK (jsonb_typeof(request_snapshot) = 'object')
);

CREATE UNIQUE INDEX uk_authorization_approval_pending
    ON authorization_approval_requests (target_type, target_id, action_code)
    WHERE deleted_at IS NULL AND status = 'PENDING';

CREATE TABLE authorization_approval_requests_aud (
    id uuid NOT NULL,
    rev integer NOT NULL,
    revtype smallint,
    target_type varchar(40),
    target_id uuid,
    action_code varchar(60),
    status varchar(30),
    requested_by_user_id uuid,
    requested_at timestamptz,
    decided_by_user_id uuid,
    decided_at timestamptz,
    decision_comment varchar(1000),
    request_snapshot jsonb,
    created_at timestamptz,
    updated_at timestamptz,
    created_by_user_id uuid,
    modified_by_user_id uuid,
    deleted_at timestamptz,
    deleted_by_user_id uuid,
    version bigint,
    PRIMARY KEY (id, rev),
    CONSTRAINT fk_authorization_approval_requests_aud_rev FOREIGN KEY (rev) REFERENCES revinfo (rev)
);

CREATE TABLE authorization_conflict_rules (
    id uuid PRIMARY KEY,
    capability_a_code varchar(160) NOT NULL,
    capability_b_code varchar(160) NOT NULL,
    severity varchar(20) NOT NULL,
    message varchar(1000) NOT NULL,
    is_blocking boolean NOT NULL DEFAULT false,
    created_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL,
    created_by_user_id uuid,
    modified_by_user_id uuid,
    deleted_at timestamptz,
    deleted_by_user_id uuid,
    version bigint NOT NULL,
    CONSTRAINT uk_authorization_conflict_rule UNIQUE (capability_a_code, capability_b_code),
    CONSTRAINT ck_authorization_conflict_severity CHECK (severity IN ('LOW', 'MEDIUM', 'HIGH', 'CRITICAL')),
    CONSTRAINT ck_authorization_conflict_distinct CHECK (capability_a_code <> capability_b_code)
);

CREATE TABLE authorization_conflict_rules_aud (
    id uuid NOT NULL,
    rev integer NOT NULL,
    revtype smallint,
    capability_a_code varchar(160),
    capability_b_code varchar(160),
    severity varchar(20),
    message varchar(1000),
    is_blocking boolean,
    created_at timestamptz,
    updated_at timestamptz,
    created_by_user_id uuid,
    modified_by_user_id uuid,
    deleted_at timestamptz,
    deleted_by_user_id uuid,
    version bigint,
    PRIMARY KEY (id, rev),
    CONSTRAINT fk_authorization_conflict_rules_aud_rev FOREIGN KEY (rev) REFERENCES revinfo (rev)
);

CREATE TABLE authorization_permission_epochs (
    id uuid PRIMARY KEY,
    principal_type varchar(20) NOT NULL,
    principal_reference varchar(200) NOT NULL,
    permission_epoch bigint NOT NULL,
    created_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL,
    created_by_user_id uuid,
    modified_by_user_id uuid,
    deleted_at timestamptz,
    deleted_by_user_id uuid,
    version bigint NOT NULL,
    CONSTRAINT uk_authorization_permission_epoch UNIQUE (principal_type, principal_reference),
    CONSTRAINT ck_authorization_permission_epoch_nonnegative CHECK (permission_epoch >= 0)
);

CREATE TABLE authorization_permission_epochs_aud (
    id uuid NOT NULL,
    rev integer NOT NULL,
    revtype smallint,
    principal_type varchar(20),
    principal_reference varchar(200),
    permission_epoch bigint,
    created_at timestamptz,
    updated_at timestamptz,
    created_by_user_id uuid,
    modified_by_user_id uuid,
    deleted_at timestamptz,
    deleted_by_user_id uuid,
    version bigint,
    PRIMARY KEY (id, rev),
    CONSTRAINT fk_authorization_permission_epochs_aud_rev FOREIGN KEY (rev) REFERENCES revinfo (rev)
);

CREATE TABLE authorization_keycloak_sync_outbox (
    id uuid PRIMARY KEY,
    aggregate_type varchar(40) NOT NULL,
    aggregate_id uuid NOT NULL,
    action_code varchar(60) NOT NULL,
    payload jsonb NOT NULL,
    expected_checksum varchar(128) NOT NULL,
    status varchar(20) NOT NULL,
    attempt_count integer NOT NULL,
    next_attempt_at timestamptz NOT NULL,
    processed_at timestamptz,
    last_error varchar(2000),
    created_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL,
    created_by_user_id uuid,
    modified_by_user_id uuid,
    deleted_at timestamptz,
    deleted_by_user_id uuid,
    version bigint NOT NULL,
    CONSTRAINT uk_authorization_keycloak_sync_idempotency UNIQUE (aggregate_type, aggregate_id, action_code, expected_checksum),
    CONSTRAINT ck_authorization_keycloak_sync_status CHECK (status IN ('PENDING', 'PROCESSING', 'SYNCED', 'FAILED', 'DRIFTED')),
    CONSTRAINT ck_authorization_keycloak_sync_attempts CHECK (attempt_count >= 0),
    CONSTRAINT ck_authorization_keycloak_sync_payload_object CHECK (jsonb_typeof(payload) = 'object')
);

CREATE INDEX ix_authorization_keycloak_sync_pending
    ON authorization_keycloak_sync_outbox (status, next_attempt_at)
    WHERE deleted_at IS NULL AND status IN ('PENDING', 'FAILED', 'DRIFTED');

CREATE TABLE authorization_keycloak_sync_outbox_aud (
    id uuid NOT NULL,
    rev integer NOT NULL,
    revtype smallint,
    aggregate_type varchar(40),
    aggregate_id uuid,
    action_code varchar(60),
    payload jsonb,
    expected_checksum varchar(128),
    status varchar(20),
    attempt_count integer,
    next_attempt_at timestamptz,
    processed_at timestamptz,
    last_error varchar(2000),
    created_at timestamptz,
    updated_at timestamptz,
    created_by_user_id uuid,
    modified_by_user_id uuid,
    deleted_at timestamptz,
    deleted_by_user_id uuid,
    version bigint,
    PRIMARY KEY (id, rev),
    CONSTRAINT fk_authorization_keycloak_sync_outbox_aud_rev FOREIGN KEY (rev) REFERENCES revinfo (rev)
);

INSERT INTO authorization_capabilities (
    id, code, service_code, name, description, risk_level, allowed_scope_types,
    manifest_version, is_assignable, registered_at, created_at, updated_at,
    created_by_user_id, modified_by_user_id, deleted_at, deleted_by_user_id, version)
SELECT permission.id,
       permission.code,
       permission.category,
       permission.name,
       COALESCE(permission.description, permission.name),
       CASE
           WHEN permission.code IN (
               'CORE_AUTHORIZATION_ROLE_MANAGE',
               'CORE_AUTHORIZATION_ASSIGN',
               'CORE_AUTHORIZATION_APPROVE',
               'CORE_AUTHORIZATION_SYNC',
               'ADMISSIONS_PAYMENT_OVERRIDE',
               'ADMISSIONS_DECISION_MAKE',
               'ADMISSIONS_OFFER_APPROVE') THEN 'CRITICAL'
           WHEN permission.code LIKE '%MANAGE%' OR permission.code LIKE '%APPROVE%' THEN 'ELEVATED'
           ELSE 'STANDARD'
       END,
       CASE
           WHEN permission.code = 'ADMISSIONS_ACADEMIC_UNIT_RECOMMEND' THEN '["ACADEMIC_UNIT"]'::jsonb
           WHEN permission.code = 'ADMISSIONS_APPLICATION_APPLY' THEN '["SELF"]'::jsonb
           ELSE '["INSTITUTION"]'::jsonb
       END,
       'core-identity-v10-bootstrap',
       true,
       now(),
       permission.created_at,
       now(),
       permission.created_by_user_id,
       permission.modified_by_user_id,
       permission.deleted_at,
       permission.deleted_by_user_id,
       0
FROM permissions permission
ON CONFLICT (code) DO NOTHING;

INSERT INTO authorization_role_bundles (
    id, code, name, description, status, is_system_managed,
    created_at, updated_at, created_by_user_id, modified_by_user_id,
    deleted_at, deleted_by_user_id, version)
SELECT role.id,
       role.code,
       role.name,
       'Migrated from the Release 1 role catalogue.',
       'PUBLISHED',
       role.is_system_managed,
       role.created_at,
       now(),
       role.created_by_user_id,
       role.modified_by_user_id,
       role.deleted_at,
       role.deleted_by_user_id,
       0
FROM roles role
ON CONFLICT (code) DO NOTHING;

INSERT INTO authorization_role_versions (
    id, role_bundle_id, version_number, status, change_summary,
    submitted_at, approved_at, published_at, definition_checksum,
    created_at, updated_at, created_by_user_id, modified_by_user_id,
    deleted_at, deleted_by_user_id, version)
SELECT gen_random_uuid(),
       bundle.id,
       1,
       'PUBLISHED',
       'Migrated Release 1 role definition.',
       now(), now(), now(), md5(bundle.code || ':1'),
       bundle.created_at, now(), bundle.created_by_user_id, bundle.modified_by_user_id,
       bundle.deleted_at, bundle.deleted_by_user_id, 0
FROM authorization_role_bundles bundle
WHERE NOT EXISTS (
    SELECT 1 FROM authorization_role_versions existing
    WHERE existing.role_bundle_id = bundle.id AND existing.version_number = 1);

UPDATE authorization_role_bundles bundle
SET current_published_version_id = role_version.id
FROM authorization_role_versions role_version
WHERE role_version.role_bundle_id = bundle.id
  AND role_version.version_number = 1
  AND bundle.current_published_version_id IS NULL;

INSERT INTO authorization_role_scope_slots (
    id, role_version_id, slot_key, scope_type, is_required, description,
    created_at, updated_at, created_by_user_id, modified_by_user_id,
    deleted_at, deleted_by_user_id, version)
SELECT gen_random_uuid(),
       role_version.id,
       CASE WHEN role.scope = 'ACADEMIC_UNIT' THEN 'academic_unit' ELSE 'institution' END,
       CASE WHEN role.scope = 'ACADEMIC_UNIT' THEN 'ACADEMIC_UNIT' ELSE 'INSTITUTION' END,
       true,
       CASE WHEN role.scope = 'ACADEMIC_UNIT'
            THEN 'Academic unit supplied when the role is assigned.'
            ELSE 'Single-institution scope.' END,
       now(), now(), NULL, NULL, NULL, NULL, 0
FROM authorization_role_versions role_version
JOIN roles role ON role.id = role_version.role_bundle_id
WHERE role_version.version_number = 1
ON CONFLICT (role_version_id, slot_key) DO NOTHING;

INSERT INTO authorization_role_version_grants (
    id, role_version_id, capability_id, scope_slot_id,
    created_at, updated_at, created_by_user_id, modified_by_user_id,
    deleted_at, deleted_by_user_id, version)
SELECT gen_random_uuid(),
       role_version.id,
       capability.id,
       scope_slot.id,
       role_permission.created_at,
       now(),
       role_permission.created_by_user_id,
       role_permission.modified_by_user_id,
       role_permission.deleted_at,
       role_permission.deleted_by_user_id,
       0
FROM role_permissions role_permission
JOIN authorization_role_versions role_version
  ON role_version.role_bundle_id = role_permission.role_id
 AND role_version.version_number = 1
JOIN authorization_capabilities capability ON capability.id = role_permission.permission_id
JOIN authorization_role_scope_slots scope_slot ON scope_slot.role_version_id = role_version.id
ON CONFLICT (role_version_id, capability_id, scope_slot_id) DO NOTHING;

INSERT INTO authorization_assignments (
    id, principal_type, principal_reference, role_bundle_id, role_version_id,
    version_policy, scope_bindings, starts_at, ends_at, status,
    requested_by_user_id, approved_by_user_id, approved_at,
    created_at, updated_at, created_by_user_id, modified_by_user_id,
    deleted_at, deleted_by_user_id, version)
SELECT assignment.id,
       'USER',
       assignment.user_id::text,
       assignment.role_id,
       NULL,
       'FLOATING',
       CASE WHEN assignment.academic_unit_id IS NULL
            THEN jsonb_build_object('institution', 'INSTITUTION')
            ELSE jsonb_build_object('academic_unit', assignment.academic_unit_id::text) END,
       assignment.starts_at,
       assignment.ends_at,
       CASE WHEN assignment.deleted_at IS NULL
                  AND (assignment.ends_at IS NULL OR assignment.ends_at > now())
            THEN 'ACTIVE' ELSE 'REVOKED' END,
       COALESCE(assignment.created_by_user_id, assignment.user_id),
       assignment.modified_by_user_id,
       assignment.updated_at,
       assignment.created_at,
       now(),
       assignment.created_by_user_id,
       assignment.modified_by_user_id,
       assignment.deleted_at,
       assignment.deleted_by_user_id,
       0
FROM user_role_assignments assignment
ON CONFLICT (id) DO NOTHING;

INSERT INTO authorization_permission_epochs (
    id, principal_type, principal_reference, permission_epoch,
    created_at, updated_at, created_by_user_id, modified_by_user_id,
    deleted_at, deleted_by_user_id, version)
SELECT gen_random_uuid(), 'USER', user_record.id::text, 1,
       now(), now(), NULL, NULL, NULL, NULL, 0
FROM users user_record
ON CONFLICT (principal_type, principal_reference) DO NOTHING;

INSERT INTO authorization_conflict_rules (
    id, capability_a_code, capability_b_code, severity, message, is_blocking,
    created_at, updated_at, created_by_user_id, modified_by_user_id,
    deleted_at, deleted_by_user_id, version)
VALUES (
    '39000000-0000-4000-8000-000000000001',
    'CORE_AUTHORIZATION_ROLE_MANAGE',
    'CORE_AUTHORIZATION_APPROVE',
    'HIGH',
    'Role makers and checkers require separate operators for each approval.',
    false,
    now(), now(), NULL, NULL, NULL, NULL, 0)
ON CONFLICT (capability_a_code, capability_b_code) DO NOTHING;

INSERT INTO authorization_keycloak_sync_outbox (
    id, aggregate_type, aggregate_id, action_code, payload, expected_checksum,
    status, attempt_count, next_attempt_at,
    created_at, updated_at, created_by_user_id, modified_by_user_id,
    deleted_at, deleted_by_user_id, version)
SELECT gen_random_uuid(),
       'ROLE_BUNDLE',
       bundle.id,
       'UPSERT_CLIENT_ROLE',
       jsonb_build_object(
           'roleCode', bundle.code,
           'roleName', bundle.name,
           'description', COALESCE(bundle.description, bundle.name)),
       md5(bundle.code || ':' || role_version.version_number::text),
       'PENDING', 0, now(),
       now(), now(), NULL, NULL, NULL, NULL, 0
FROM authorization_role_bundles bundle
JOIN authorization_role_versions role_version ON role_version.id = bundle.current_published_version_id
ON CONFLICT (aggregate_type, aggregate_id, action_code, expected_checksum) DO NOTHING;

INSERT INTO authorization_keycloak_sync_outbox (
    id, aggregate_type, aggregate_id, action_code, payload, expected_checksum,
    status, attempt_count, next_attempt_at,
    created_at, updated_at, created_by_user_id, modified_by_user_id,
    deleted_at, deleted_by_user_id, version)
SELECT gen_random_uuid(),
       'ASSIGNMENT',
       assignment.id,
       'ASSIGN_CLIENT_ROLE',
       jsonb_build_object(
           'principalType', assignment.principal_type,
           'principalReference', assignment.principal_reference,
           'roleCode', bundle.code),
       md5(assignment.id::text || ':active'),
       'PENDING', 0, now(),
       now(), now(), NULL, NULL, NULL, NULL, 0
FROM authorization_assignments assignment
JOIN authorization_role_bundles bundle ON bundle.id = assignment.role_bundle_id
WHERE assignment.status = 'ACTIVE'
ON CONFLICT (aggregate_type, aggregate_id, action_code, expected_checksum) DO NOTHING;
