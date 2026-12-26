-- Author: Tinashe K
ALTER TABLE public.academic_years DROP CONSTRAINT ex_academic_years_effectivity;

-- The selected year owns the intake even when applications span other years.
CREATE OR REPLACE FUNCTION public.validate_intake_dates() RETURNS trigger
    LANGUAGE plpgsql
    AS $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM public.academic_years
        WHERE id = NEW.academic_year_id AND deleted_at IS NULL AND status <> 'ARCHIVED'
    ) THEN
        RAISE EXCEPTION 'The intake requires an existing, non-archived academic year.' USING ERRCODE = '23514';
    END IF;
    RETURN NEW;
END;
$$;
