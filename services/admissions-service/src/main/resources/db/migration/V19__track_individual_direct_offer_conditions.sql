-- Author: Tinashe K
ALTER TABLE offer_conditions ADD COLUMN due_date date, ALTER COLUMN description TYPE text;
ALTER TABLE offer_conditions_aud ADD COLUMN due_date date, ALTER COLUMN description TYPE text;

-- Earlier direct letters held their terms only as prose. Keep the original text, with
-- no inferred deadline or fulfilment, for open offers still under Admissions control.
INSERT INTO offer_conditions
  (id, offer_id, condition_code, description, required, status, created_at, updated_at,
   created_by_user_id, modified_by_user_id, version)
SELECT gen_random_uuid(), offer.id, 'ORIGINAL_LETTER', offer.conditions_text, true, 'PENDING',
       now(), now(), offer.created_by_user_id, offer.modified_by_user_id, 0
FROM offers offer
WHERE offer.offer_batch_id IS NULL AND offer.deleted_at IS NULL
  AND offer.offer_type = 'CONDITIONAL' AND btrim(offer.conditions_text) <> ''
  AND offer.status IN ('DRAFT','APPROVED','SENT','ACCEPTED')
  AND offer.conversion_requested_at IS NULL AND offer.converted_at IS NULL
  AND NOT EXISTS (SELECT 1 FROM offer_conditions entry WHERE entry.offer_id=offer.id AND entry.deleted_at IS NULL);
