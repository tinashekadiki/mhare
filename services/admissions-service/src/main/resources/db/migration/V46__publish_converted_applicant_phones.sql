-- Author: Tinashe K
-- One-time contact handoff. Do not replay conversion or provisioning.
WITH contacts AS (
    SELECT gen_random_uuid() AS event_id, o.id AS offer_id, o.converted_student_id AS student_id,
           p.user_id, trim(p.primary_phone) AS phone
    FROM offers o
    JOIN applications a ON a.id = o.application_id AND a.deleted_at IS NULL
    JOIN applicants p ON p.id = a.applicant_id AND p.deleted_at IS NULL
    WHERE o.status = 'CONVERTED' AND o.deleted_at IS NULL
      AND nullif(trim(p.primary_phone), '') IS NOT NULL
)
INSERT INTO integration_outbox
    (id, event_type, routing_key, payload, occurred_at, status, next_attempt_at, created_at, updated_at)
SELECT event_id, 'admissions.converted-applicant-phone.v1', 'admissions.converted-applicant-phone.v1',
       jsonb_build_object('eventId', event_id, 'schemaVersion', 1, 'studentId', student_id,
                          'userId', user_id, 'offerId', offer_id, 'primaryPhone', phone),
       now(), 'PENDING', now() + interval '90 seconds', now(), now()
FROM contacts;
