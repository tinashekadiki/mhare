-- Author: Tinashe K
-- Preserve offer lineage while allowing an approved transfer to create one successor enrolment.

ALTER TABLE student_programme_enrolments
  ADD COLUMN predecessor_enrolment_id uuid REFERENCES student_programme_enrolments(id),
  DROP CONSTRAINT uk_student_programme_enrolments_offer;

ALTER TABLE student_programme_enrolments_aud
  ADD COLUMN predecessor_enrolment_id uuid;

CREATE UNIQUE INDEX uk_student_programme_enrolment_origin_offer
  ON student_programme_enrolments(source_offer_id)
  WHERE deleted_at IS NULL AND predecessor_enrolment_id IS NULL;

CREATE UNIQUE INDEX uk_student_programme_enrolment_transfer_successor
  ON student_programme_enrolments(predecessor_enrolment_id)
  WHERE deleted_at IS NULL AND predecessor_enrolment_id IS NOT NULL;
