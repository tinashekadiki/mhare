-- Author: Tinashe K
-- Applications created from an Academic Setup intake have no admission cycle, so
-- academic-year scoping could not find them. Record the intake's academic year.

ALTER TABLE applications
    ADD COLUMN intake_academic_year_id uuid;

ALTER TABLE applications_aud
    ADD COLUMN intake_academic_year_id uuid;

UPDATE applications application_record
SET intake_academic_year_id = cycle.academic_year_id
FROM admission_cycles cycle
WHERE cycle.id = application_record.admission_cycle_id;

CREATE INDEX idx_applications_intake_academic_year
    ON applications (intake_academic_year_id);
