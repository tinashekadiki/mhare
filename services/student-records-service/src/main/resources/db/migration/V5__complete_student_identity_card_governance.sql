-- Author: Tinashe K

WITH latest_confirmed_registration AS (
  SELECT DISTINCT ON (student_id, programme_enrolment_id)
    student_id,
    programme_enrolment_id,
    owning_academic_unit_code,
    owning_academic_unit_name
  FROM registration_sessions
  WHERE status = 'CONFIRMED' AND deleted_at IS NULL
  ORDER BY student_id,
           programme_enrolment_id,
           confirmed_at DESC NULLS LAST,
           initiated_at DESC
)
UPDATE student_identity_cards card
SET academic_unit_code = registration.owning_academic_unit_code,
    academic_unit_name = registration.owning_academic_unit_name
FROM latest_confirmed_registration registration
WHERE registration.student_id = card.student_id
  AND registration.programme_enrolment_id = card.programme_enrolment_id
  AND (card.academic_unit_code IS NULL OR card.academic_unit_name IS NULL);

ALTER TABLE student_identity_cards
  ALTER COLUMN academic_unit_code SET NOT NULL,
  ALTER COLUMN academic_unit_name SET NOT NULL;

ALTER TABLE student_identity_card_events
  ADD COLUMN event_type varchar(30);

UPDATE student_identity_card_events
SET event_type = CASE
  WHEN from_status IS NULL AND to_status = 'REQUESTED' THEN 'REQUEST'
  WHEN from_status = 'REQUESTED' AND to_status = 'GENERATING' THEN 'GENERATION'
  WHEN to_status = 'ISSUED' AND from_status <> 'ISSUED' THEN 'ISSUE'
  WHEN from_status = 'ISSUED' AND to_status = 'ISSUED' THEN 'REPRINT'
  WHEN to_status = 'REPLACED' THEN 'REPLACEMENT'
  WHEN to_status = 'LOST' THEN 'LOSS'
  WHEN to_status = 'STOLEN' THEN 'THEFT'
  WHEN to_status = 'EXPIRED' THEN 'EXPIRY'
  WHEN to_status = 'CANCELLED' THEN 'CANCELLATION'
  ELSE 'FAILURE'
END;

ALTER TABLE student_identity_card_events
  ALTER COLUMN event_type SET NOT NULL,
  ADD CONSTRAINT ck_student_identity_card_events_type CHECK (
    event_type IN ('REQUEST', 'GENERATION', 'ISSUE', 'REPRINT', 'REPLACEMENT',
                   'LOSS', 'THEFT', 'EXPIRY', 'CANCELLATION', 'FAILURE'));

ALTER TABLE student_identity_card_events_aud
  ADD COLUMN event_type varchar(30);
