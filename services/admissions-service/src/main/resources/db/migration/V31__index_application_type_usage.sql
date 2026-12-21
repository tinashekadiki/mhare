-- Author: Tinashe K
-- Each row in the register checks for a first match, including historical revisions.
CREATE INDEX ix_applications_type ON applications (application_type_id);
CREATE INDEX ix_applications_aud_type ON applications_aud (application_type_id);
CREATE INDEX ix_application_fees_type ON application_fees (application_type_id);
CREATE INDEX ix_application_fees_aud_type ON application_fees_aud (application_type_id);
CREATE INDEX ix_admission_cycles_type ON admission_cycles (application_type_id);
CREATE INDEX ix_admission_cycles_aud_type ON admission_cycles_aud (application_type_id);
CREATE INDEX ix_admission_requirement_sets_type ON admission_requirement_sets (application_type_id);
CREATE INDEX ix_admission_requirement_sets_aud_type ON admission_requirement_sets_aud (application_type_id);
