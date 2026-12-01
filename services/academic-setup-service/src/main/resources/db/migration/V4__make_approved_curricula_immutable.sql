-- Author: Tinashe K
-- Approved curriculum versions are immutable. Corrections require a replacement draft version.

CREATE OR REPLACE FUNCTION public.protect_approved_curriculum() RETURNS trigger
    LANGUAGE plpgsql
AS $$
DECLARE
    parent_version_id uuid;
    parent_status varchar(20);
BEGIN
    parent_version_id := CASE
        WHEN TG_OP = 'INSERT' THEN NEW.programme_version_id
        ELSE OLD.programme_version_id
    END;

    SELECT status INTO parent_status
    FROM programme_versions
    WHERE id = parent_version_id;

    IF parent_status IS NULL THEN
        RAISE EXCEPTION 'The parent programme version does not exist.' USING ERRCODE = '23503';
    END IF;

    IF parent_status <> 'DRAFT' THEN
        RAISE EXCEPTION 'Only a draft curriculum can be amended; create a replacement programme version.'
            USING ERRCODE = '23514';
    END IF;

    IF TG_OP = 'UPDATE' AND (
        NEW.programme_version_id IS DISTINCT FROM OLD.programme_version_id
        OR NEW.module_id IS DISTINCT FROM OLD.module_id
    ) THEN
        RAISE EXCEPTION 'A curriculum Module identity cannot be changed; amend its draft placement instead.'
            USING ERRCODE = '23514';
    END IF;

    RETURN CASE WHEN TG_OP = 'DELETE' THEN OLD ELSE NEW END;
END;
$$;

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
       AND NEW.approved_by_user_id = OLD.created_by_user_id THEN
        RAISE EXCEPTION 'The programme-version creator cannot approve the same version.'
            USING ERRCODE = '23514';
    END IF;

    IF OLD.status = 'DRAFT' AND NEW.status NOT IN ('DRAFT', 'APPROVED') THEN
        RAISE EXCEPTION 'A draft programme version must be approved before it can be retired.'
            USING ERRCODE = '23514';
    END IF;

    IF OLD.status = 'APPROVED' AND (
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

CREATE FUNCTION public.protect_programme_entry_option_history() RETURNS trigger
    LANGUAGE plpgsql
AS $$
DECLARE
    parent_version_id uuid;
    parent_status varchar(20);
BEGIN
    parent_version_id := CASE
        WHEN TG_OP = 'INSERT' THEN NEW.programme_version_id
        ELSE OLD.programme_version_id
    END;

    SELECT status INTO parent_status
    FROM programme_versions
    WHERE id = parent_version_id;

    IF parent_status IS NULL THEN
        RAISE EXCEPTION 'The parent programme version does not exist.' USING ERRCODE = '23503';
    END IF;

    IF parent_status <> 'DRAFT' THEN
        RAISE EXCEPTION 'Approved and retired programme entry options are immutable.'
            USING ERRCODE = '23514';
    END IF;

    RETURN CASE WHEN TG_OP = 'DELETE' THEN OLD ELSE NEW END;
END;
$$;

CREATE TRIGGER trg_protect_programme_entry_option_history
    BEFORE INSERT OR UPDATE OR DELETE ON public.programme_entry_options
    FOR EACH ROW EXECUTE FUNCTION public.protect_programme_entry_option_history();
