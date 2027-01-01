-- Author: Tinashe K
-- Existing applications retain their original qualification workflow.
ALTER TABLE applications ADD COLUMN entry_type varchar(16)
    CHECK (entry_type IN ('NORMAL', 'SPECIAL', 'MATURE'));
ALTER TABLE applications_aud ADD COLUMN entry_type varchar(16);
ALTER TABLE applicant_qualification_sittings ADD COLUMN school_attendance_id uuid
    REFERENCES applicant_school_attendance(id);
ALTER TABLE applicant_qualification_sittings_aud ADD COLUMN school_attendance_id uuid;
