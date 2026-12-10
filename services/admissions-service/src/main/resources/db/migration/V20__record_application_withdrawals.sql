-- Author: Tinashe K
ALTER TABLE applications ADD COLUMN withdrawal_requested_at timestamptz, ADD COLUMN withdrawal_requested_by_user_id uuid, ADD COLUMN withdrawal_request_reason varchar(1000), ADD COLUMN withdrawn_at timestamptz, ADD COLUMN withdrawn_by_user_id uuid;
ALTER TABLE applications_aud ADD COLUMN withdrawal_requested_at timestamptz, ADD COLUMN withdrawal_requested_by_user_id uuid, ADD COLUMN withdrawal_request_reason varchar(1000), ADD COLUMN withdrawn_at timestamptz, ADD COLUMN withdrawn_by_user_id uuid;
ALTER TABLE applications ADD CONSTRAINT ck_withdrawal_request_complete CHECK (num_nonnulls(withdrawal_requested_at,withdrawal_requested_by_user_id,withdrawal_request_reason) IN (0,3));
CREATE OR REPLACE FUNCTION public.validate_offer_transition() RETURNS trigger
    LANGUAGE plpgsql
    AS $$
BEGIN
    IF OLD.status = NEW.status THEN
        RETURN NEW;
    END IF;
    IF NOT (
        (OLD.status = 'DRAFT' AND NEW.status IN ('APPROVED', 'SENT', 'WITHDRAWN'))
        OR (OLD.status = 'APPROVED' AND NEW.status IN ('SENT', 'WITHDRAWN'))
        OR (OLD.status = 'SENT' AND NEW.status IN ('ACCEPTED', 'DECLINED', 'EXPIRED', 'WITHDRAWN'))
        OR (OLD.status = 'ACCEPTED' AND (NEW.status = 'CONVERTED' OR
          (NEW.status = 'WITHDRAWN' AND OLD.conversion_requested_at IS NULL
           AND EXISTS (SELECT 1 FROM applications a WHERE a.id = NEW.application_id AND a.status = 'WITHDRAWN'))))
    ) THEN
        RAISE EXCEPTION 'Invalid offer transition from % to %', OLD.status, NEW.status;
    END IF;
    RETURN NEW;
END;
$$;
