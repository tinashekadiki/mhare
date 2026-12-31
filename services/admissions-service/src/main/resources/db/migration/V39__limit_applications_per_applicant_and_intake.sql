-- Author: Tinashe K
-- Drafts and completed applications reserve the intake across all application types.
CREATE UNIQUE INDEX uk_applications_applicant_intake
    ON applications (applicant_id, intake_id)
    WHERE deleted_at IS NULL;
