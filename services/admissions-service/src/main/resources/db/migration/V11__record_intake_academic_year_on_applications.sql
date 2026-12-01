-- Author: Tinashe K
-- Applications created from an Academic Setup intake have no admission cycle, so
-- academic-year scoping could not find them. Record the intake's academic year.
-- Renumbered from V9, which collided with V9__govern_capacity_aware_programme_reassignment; idempotent
-- because some databases already applied it as V9.

ALTER TABLE applications
    ADD COLUMN IF NOT EXISTS intake_academic_year_id uuid;

ALTER TABLE applications_aud
    ADD COLUMN IF NOT EXISTS intake_academic_year_id uuid;

UPDATE applications application_record
SET intake_academic_year_id = cycle.academic_year_id
FROM admission_cycles cycle
WHERE cycle.id = application_record.admission_cycle_id
  AND application_record.intake_academic_year_id IS NULL;

CREATE INDEX IF NOT EXISTS idx_applications_intake_academic_year
    ON applications (intake_academic_year_id);
