-- Author: Tinashe K
-- Replace the original all-applicant identity placeholder with explicit category-scoped evidence.
-- Existing application snapshots remain immutable; this changes route definitions for future drafts.

WITH default_identity_routes AS (
    SELECT DISTINCT application_type_id
    FROM application_type_document_requirements
    WHERE requirement_code = 'IDENTITY_DOCUMENT'
      AND is_active
      AND deleted_at IS NULL
)
INSERT INTO application_type_document_requirements (
    id,
    application_type_id,
    requirement_code,
    requirement_name,
    is_required,
    capture_section_code,
    sort_order,
    is_active,
    created_at,
    updated_at,
    created_by_user_id,
    modified_by_user_id,
    deleted_at,
    deleted_by_user_id,
    version
)
SELECT
    gen_random_uuid(),
    route.application_type_id,
    requirement.requirement_code,
    requirement.requirement_name,
    true,
    'PERSONAL_DETAILS',
    requirement.sort_order,
    true,
    CURRENT_TIMESTAMP,
    CURRENT_TIMESTAMP,
    NULL,
    NULL,
    NULL,
    NULL,
    0
FROM default_identity_routes route
CROSS JOIN (
    VALUES
        ('NATIONAL_ID', 'National ID', 10),
        ('BIRTH_CERTIFICATE', 'Birth certificate', 20),
        ('PASSPORT', 'Passport', 30)
) AS requirement(requirement_code, requirement_name, sort_order)
ON CONFLICT (application_type_id, requirement_code) DO NOTHING;

WITH category_assignments AS (
    SELECT 'NATIONAL_ID'::varchar AS requirement_code, 'LOCAL'::varchar AS applicant_category_code
    UNION ALL SELECT 'BIRTH_CERTIFICATE', 'LOCAL'
    UNION ALL SELECT 'PASSPORT', 'SADC'
    UNION ALL SELECT 'PASSPORT', 'INTERNATIONAL'
    UNION ALL SELECT 'PASSPORT', 'CLE'
)
INSERT INTO application_type_document_requirement_categories (
    id,
    document_requirement_id,
    applicant_category_code,
    created_at,
    updated_at,
    created_by_user_id,
    modified_by_user_id,
    deleted_at,
    deleted_by_user_id,
    version
)
SELECT
    gen_random_uuid(),
    requirement.id,
    assignment.applicant_category_code,
    CURRENT_TIMESTAMP,
    CURRENT_TIMESTAMP,
    NULL,
    NULL,
    NULL,
    NULL,
    0
FROM application_type_document_requirements requirement
JOIN category_assignments assignment
  ON assignment.requirement_code = requirement.requirement_code
WHERE requirement.deleted_at IS NULL
  AND requirement.is_active
  AND EXISTS (
      SELECT 1
      FROM application_type_document_requirements original
      WHERE original.application_type_id = requirement.application_type_id
        AND original.requirement_code = 'IDENTITY_DOCUMENT'
        AND original.deleted_at IS NULL
  )
ON CONFLICT DO NOTHING;

UPDATE application_type_document_requirements requirement
SET sort_order = 40,
    updated_at = CURRENT_TIMESTAMP,
    version = version + 1
WHERE requirement.requirement_code = 'ACADEMIC_QUALIFICATION_EVIDENCE'
  AND requirement.deleted_at IS NULL
  AND EXISTS (
      SELECT 1
      FROM application_type_document_requirements original
      WHERE original.application_type_id = requirement.application_type_id
        AND original.requirement_code = 'IDENTITY_DOCUMENT'
        AND original.deleted_at IS NULL
  );

UPDATE application_type_document_requirements
SET is_active = false,
    updated_at = CURRENT_TIMESTAMP,
    version = version + 1
WHERE requirement_code = 'IDENTITY_DOCUMENT'
  AND is_active
  AND deleted_at IS NULL;
