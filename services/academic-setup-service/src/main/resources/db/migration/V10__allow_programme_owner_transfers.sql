-- Author: Tinashe K
-- Ownership is editable. The separate owner trigger still enforces leaf eligibility.
CREATE OR REPLACE FUNCTION public.protect_active_programme_identity() RETURNS trigger
    LANGUAGE plpgsql
    AS $$
BEGIN
    IF OLD.status <> 'DRAFT' AND NEW.code IS DISTINCT FROM OLD.code THEN
        RAISE EXCEPTION 'Programme code cannot change after activation.' USING ERRCODE = '23514';
    END IF;
    RETURN NEW;
END;
$$;
