-- Author: Tinashe K
ALTER TABLE admission_requirement_sets
    ADD COLUMN criteria_source_id uuid REFERENCES admission_requirement_sets(id),
    ADD CONSTRAINT ck_requirement_source_is_distinct CHECK (criteria_source_id <> id);
ALTER TABLE admission_requirement_sets_aud ADD COLUMN criteria_source_id uuid;
