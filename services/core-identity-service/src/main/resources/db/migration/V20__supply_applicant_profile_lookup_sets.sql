-- Author: Tinashe K
-- Move existing applicant choices into the staff-managed reference register.
INSERT INTO lookup_sets (id, code, name, description, created_at, updated_at, version)
VALUES
    (gen_random_uuid(), 'DISABILITY_STATUSES', 'Disability statuses',
     'Disability status on the applicant profile.', now(), now(), 0),
    (gen_random_uuid(), 'NEXT_OF_KIN_RELATIONSHIPS', 'Next of kin relationships',
     'Relationship of a next of kin contact to the applicant.', now(), now(), 0)
ON CONFLICT (code) DO NOTHING;

-- Preserve configured labels, ordering, deactivations and soft deletions.
INSERT INTO lookup_values (id, lookup_set_id, code, name, sort_order, is_active, created_at, updated_at, version)
SELECT gen_random_uuid(), dataset.id, choice.code, choice.name, choice.sort_order, true, now(), now(), 0
FROM (VALUES
    ('DISABILITY_STATUSES', 'NONE', 'None', 10),
    ('DISABILITY_STATUSES', 'DECLARED', 'Declared', 20),
    ('NEXT_OF_KIN_RELATIONSHIPS', 'PARENT', 'Parent', 10),
    ('NEXT_OF_KIN_RELATIONSHIPS', 'SPOUSE', 'Spouse', 20),
    ('NEXT_OF_KIN_RELATIONSHIPS', 'SIBLING', 'Sibling', 30),
    ('NEXT_OF_KIN_RELATIONSHIPS', 'GUARDIAN', 'Guardian', 40),
    ('NEXT_OF_KIN_RELATIONSHIPS', 'RELATIVE', 'Relative', 50),
    ('NEXT_OF_KIN_RELATIONSHIPS', 'OTHER', 'Other', 60),
    ('APPLICANT_CATEGORIES', 'SADC', 'SADC', 15),
    ('APPLICANT_CATEGORIES', 'CLE', 'Continuing legal education applicant', 40)
) AS choice(dataset_code, code, name, sort_order)
JOIN lookup_sets dataset ON dataset.code = choice.dataset_code
WHERE dataset.deleted_at IS NULL
ON CONFLICT (lookup_set_id, code) DO NOTHING;
