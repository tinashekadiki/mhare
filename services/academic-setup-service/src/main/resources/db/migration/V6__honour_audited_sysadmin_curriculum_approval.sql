-- Author: Tinashe K
CREATE OR REPLACE FUNCTION public.protect_programme_version_history() RETURNS trigger
    LANGUAGE plpgsql
AS $$
BEGIN
    IF OLD.status = 'RETIRED' THEN
        RAISE EXCEPTION 'A retired programme version is immutable.' USING ERRCODE = '23514';
    END IF;

    IF OLD.status = 'DRAFT'
       AND NEW.status = 'APPROVED'
       AND OLD.created_by_user_id IS NOT NULL
       AND NEW.approved_by_user_id = OLD.created_by_user_id
       AND (NEW.sysadmin_decisions ->> 'approval') IS DISTINCT FROM NEW.approved_by_user_id::text THEN
        RAISE EXCEPTION 'The programme-version creator cannot approve the same version.'
            USING ERRCODE = '23514';
    END IF;

    IF OLD.status = 'DRAFT' AND NEW.status NOT IN ('DRAFT', 'APPROVED') THEN
        RAISE EXCEPTION 'A draft programme version must be approved before it can be retired.'
            USING ERRCODE = '23514';
    END IF;

    IF OLD.status = 'APPROVED' AND (
        NEW.sysadmin_decisions IS DISTINCT FROM OLD.sysadmin_decisions OR
        NEW.programme_id IS DISTINCT FROM OLD.programme_id
        OR NEW.version_code IS DISTINCT FROM OLD.version_code
        OR NEW.effective_from IS DISTINCT FROM OLD.effective_from
        OR NEW.approved_by_user_id IS DISTINCT FROM OLD.approved_by_user_id
        OR NEW.approved_at IS DISTINCT FROM OLD.approved_at
        OR NEW.minimum_entry_option_selections IS DISTINCT FROM OLD.minimum_entry_option_selections
        OR NEW.maximum_entry_option_selections IS DISTINCT FROM OLD.maximum_entry_option_selections
        OR NEW.status NOT IN ('APPROVED', 'RETIRED')
        OR (NEW.status = 'APPROVED' AND NEW.effective_to IS DISTINCT FROM OLD.effective_to)
    ) THEN
        RAISE EXCEPTION 'Approved programme version history is immutable.' USING ERRCODE = '23514';
    END IF;

    RETURN NEW;
END;
$$;
