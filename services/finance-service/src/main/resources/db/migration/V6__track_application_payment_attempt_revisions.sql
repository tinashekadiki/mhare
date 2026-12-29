-- Author: Tinashe K
ALTER TABLE application_payment_references ADD COLUMN attempt_count bigint NOT NULL DEFAULT 0 CHECK (attempt_count >= 0);
ALTER TABLE application_payment_references_aud ADD COLUMN attempt_count bigint;
-- Retain existing references and count attempts across both online channels.
UPDATE application_payment_references r SET attempt_count = history.attempts
FROM (
    SELECT payment_reference_id, count(*) AS attempts FROM (
        SELECT payment_reference_id FROM application_payment_provider_attempts
        UNION ALL
        SELECT payment_reference_id FROM ecocash_payment_attempts
    ) entries GROUP BY payment_reference_id
) history WHERE r.id = history.payment_reference_id;
