-- Author: Tinashe K
-- Award subjects may be examined in a different year from the award itself.
ALTER TABLE applicant_qualification_results
    ADD COLUMN exam_body_id uuid REFERENCES exam_bodies(id),
    ADD COLUMN exam_year integer CHECK (exam_year BETWEEN 1900 AND 2200);
ALTER TABLE applicant_qualification_results_aud
    ADD COLUMN exam_body_id uuid,
    ADD COLUMN exam_year integer;
