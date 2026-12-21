-- Author: Tinashe K
ALTER TABLE application_types
    ADD COLUMN archived_at timestamptz,
    ADD COLUMN archived_by_user_id uuid,
    ADD CONSTRAINT application_type_archive_state CHECK (
        (archived_at IS NULL) = (archived_by_user_id IS NULL)
        AND (archived_at IS NULL OR (NOT is_active AND deleted_at IS NULL))
    );
ALTER TABLE application_types_aud
    ADD COLUMN archived_at timestamptz,
    ADD COLUMN archived_by_user_id uuid;

-- Type-owned defaults (sections, documents and programme rules) are configuration.
-- A past reference still counts if a record was reassigned or soft-deleted.
CREATE VIEW application_type_usage AS
    SELECT application_type_id FROM applications
    UNION ALL SELECT application_type_id FROM applications_aud
    UNION ALL SELECT application_type_id FROM application_fees
    UNION ALL SELECT application_type_id FROM application_fees_aud
    UNION ALL SELECT application_type_id FROM admission_cycles
    UNION ALL SELECT application_type_id FROM admission_cycles_aud
    UNION ALL SELECT application_type_id FROM admission_requirement_sets
    UNION ALL SELECT application_type_id FROM admission_requirement_sets_aud;

-- Serialize new references with retirement. Preserve updates to existing records.
CREATE FUNCTION check_current_application_type() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP = 'UPDATE' AND OLD.application_type_id IS NOT DISTINCT FROM NEW.application_type_id THEN
        RETURN NEW;
    END IF;
    PERFORM 1 FROM application_types
      WHERE id = NEW.application_type_id AND deleted_at IS NULL AND archived_at IS NULL
      FOR SHARE;
    IF NOT FOUND THEN
        RAISE EXCEPTION 'Application type is no longer available' USING ERRCODE = '23503';
    END IF;
    RETURN NEW;
END;
$$;

DO $$
DECLARE
    referencing_table text;
BEGIN
    FOREACH referencing_table IN ARRAY ARRAY['applications', 'application_fees', 'admission_cycles', 'admission_requirement_sets']
    LOOP
        EXECUTE format('CREATE TRIGGER check_current_application_type
            BEFORE INSERT OR UPDATE OF application_type_id ON %I
            FOR EACH ROW WHEN (NEW.application_type_id IS NOT NULL)
            EXECUTE FUNCTION check_current_application_type()', referencing_table);
    END LOOP;
END;
$$;
