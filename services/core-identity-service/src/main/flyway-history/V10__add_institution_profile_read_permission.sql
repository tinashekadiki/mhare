-- Author: Tinashe K
-- Read-only institution profile access for staff who generate institution documents, such as
-- Admissions officers producing offer letters. Maintaining the profile still needs
-- CORE_INSTITUTION_MANAGE.

INSERT INTO permissions (id, code, name, category, description, created_at, updated_at, version)
VALUES
  ('20000000-0000-4000-8000-000000000201', 'CORE_INSTITUTION_READ', 'Read institution profile', 'CORE', 'Read institution identity, contact, branding, and payment details for official documents.', now(), now(), 0);

INSERT INTO role_permissions (id, role_id, permission_id, created_at, updated_at, version)
SELECT gen_random_uuid(), role_id, permission_id, now(), now(), 0
FROM (
  VALUES
    ('10000000-0000-4000-8000-000000000001'::uuid, '20000000-0000-4000-8000-000000000201'::uuid),
    ('10000000-0000-4000-8000-000000000002'::uuid, '20000000-0000-4000-8000-000000000201'::uuid)
) AS grants(role_id, permission_id);
