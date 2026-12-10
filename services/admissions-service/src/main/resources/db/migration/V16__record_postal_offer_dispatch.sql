-- Author: Tinashe K
ALTER TABLE offer_dispatches ADD COLUMN postal_request_id uuid, ADD COLUMN recorded_by_user_id uuid;
ALTER TABLE offer_dispatches_aud ADD COLUMN postal_request_id uuid, ADD COLUMN recorded_by_user_id uuid;
CREATE UNIQUE INDEX uk_offer_dispatch_postal_request ON offer_dispatches (offer_publication_id, postal_request_id)
  WHERE postal_request_id IS NOT NULL;
ALTER TABLE offer_dispatches ADD CONSTRAINT ck_recorded_postal_dispatch
  CHECK (postal_request_id IS NULL OR (delivery_method_code = 'POSTAL' AND recorded_by_user_id IS NOT NULL
     AND offer_publication_id IS NOT NULL AND sent_at IS NOT NULL AND status = 'SENT'));
DROP INDEX uk_offer_dispatch_publication_attempt;
CREATE UNIQUE INDEX uk_offer_dispatch_publication_attempt ON offer_dispatches
  (offer_publication_id, delivery_method_code, attempt_number)
  WHERE offer_publication_id IS NOT NULL AND deleted_at IS NULL;
