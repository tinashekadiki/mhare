-- Author: Tinashe K
ALTER TABLE student_programme_enrolments ALTER COLUMN programme_version_id DROP NOT NULL;

-- Permit only the first assignment. The registration integrity trigger still requires a matching version.
CREATE OR REPLACE FUNCTION public.prevent_student_enrolment_source_mutation() RETURNS trigger
    LANGUAGE plpgsql
    AS $$
BEGIN
    IF ROW(
            NEW.student_id,
            NEW.source_offer_id,
            NEW.source_programme_choice_id,
            NEW.programme_id,
            NEW.programme_code,
            NEW.programme_name,
            NEW.intake_id,
            NEW.commencement_date
        ) IS DISTINCT FROM ROW(
            OLD.student_id,
            OLD.source_offer_id,
            OLD.source_programme_choice_id,
            OLD.programme_id,
            OLD.programme_code,
            OLD.programme_name,
            OLD.intake_id,
            OLD.commencement_date
        ) OR (OLD.programme_version_id IS NOT NULL
              AND NEW.programme_version_id IS DISTINCT FROM OLD.programme_version_id) THEN
        RAISE EXCEPTION 'Accepted-offer programme snapshot is immutable';
    END IF;
    RETURN NEW;
END;
$$;
