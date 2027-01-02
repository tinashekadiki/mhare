-- Author: Tinashe K
-- Keep any existing configuration, including deactivated or retired values.
INSERT INTO lookup_values (id, lookup_set_id, code, name, sort_order, is_active, created_at, updated_at, version)
SELECT gen_random_uuid(), id, 'OTHER', 'Other', 30, true, now(), now(), 0
FROM lookup_sets
WHERE code = 'DISABILITY_STATUSES' AND deleted_at IS NULL
ON CONFLICT (lookup_set_id, code) DO NOTHING;
