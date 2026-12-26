-- Author: Tinashe K
ALTER TABLE application_programme_option_snapshots
    ALTER COLUMN programme_version_id DROP NOT NULL,
    ALTER COLUMN programme_version_code DROP NOT NULL,
    ADD CONSTRAINT ck_option_snapshot_curriculum_pair
        CHECK ((programme_version_id IS NULL) = (programme_version_code IS NULL));

ALTER TABLE application_programme_choices
    DROP CONSTRAINT ck_application_choice_validated_snapshot,
    ADD CONSTRAINT ck_application_choice_validated_snapshot CHECK (
        catalogue_snapshot_status = 'LEGACY_UNRESOLVED' OR (
            programme_code IS NOT NULL AND programme_name IS NOT NULL
            AND award_name IS NOT NULL AND owning_academic_unit_id IS NOT NULL
            AND owning_academic_unit_name IS NOT NULL
            AND (programme_version_id IS NULL) = (programme_version_code IS NULL)
        )
    );

ALTER TABLE offers ALTER COLUMN programme_version_id DROP NOT NULL;

-- A versionless choice must produce a versionless offer, and vice versa.
CREATE OR REPLACE FUNCTION public.validate_offer_source() RETURNS trigger
    LANGUAGE plpgsql
    AS $$
DECLARE
    source_application_id uuid;
    source_programme_id uuid;
    source_programme_version_id uuid;
    source_intake_id uuid;
    source_is_approved boolean;
    response_exists boolean;
BEGIN
    IF TG_OP = 'UPDATE' THEN
        IF OLD.application_id IS DISTINCT FROM NEW.application_id
           OR OLD.programme_choice_id IS DISTINCT FROM NEW.programme_choice_id
           OR OLD.offer_batch_id IS DISTINCT FROM NEW.offer_batch_id
           OR OLD.programme_choice_decision_id IS DISTINCT FROM NEW.programme_choice_decision_id
           OR OLD.programme_id IS DISTINCT FROM NEW.programme_id
           OR OLD.programme_version_id IS DISTINCT FROM NEW.programme_version_id
           OR OLD.programme_code IS DISTINCT FROM NEW.programme_code
           OR OLD.programme_name IS DISTINCT FROM NEW.programme_name
           OR OLD.intake_id IS DISTINCT FROM NEW.intake_id
           OR OLD.offer_number IS DISTINCT FROM NEW.offer_number THEN
            RAISE EXCEPTION 'An offer source snapshot is immutable after creation';
        END IF;

        SELECT EXISTS (
            SELECT 1 FROM offer_responses response
            WHERE response.offer_id = OLD.id AND response.deleted_at IS NULL
        ) INTO response_exists;
        IF response_exists AND (
            OLD.offer_type IS DISTINCT FROM NEW.offer_type
            OR OLD.conditions_text IS DISTINCT FROM NEW.conditions_text
            OR OLD.acceptance_deadline IS DISTINCT FROM NEW.acceptance_deadline
            OR OLD.registration_date IS DISTINCT FROM NEW.registration_date
            OR OLD.orientation_date IS DISTINCT FROM NEW.orientation_date
            OR OLD.commencement_date IS DISTINCT FROM NEW.commencement_date
            OR OLD.generated_document_id IS DISTINCT FROM NEW.generated_document_id
            OR OLD.current_document_version_id IS DISTINCT FROM NEW.current_document_version_id
            OR OLD.current_publication_id IS DISTINCT FROM NEW.current_publication_id
        ) THEN
            RAISE EXCEPTION 'An answered offer and its published document are immutable';
        END IF;
        RETURN NEW;
    END IF;

    IF NEW.offer_batch_id IS NOT NULL OR NEW.programme_choice_decision_id IS NULL THEN
        RAISE EXCEPTION 'New offers require a direct admitted programme-choice decision and cannot use an offer batch';
    END IF;

    SELECT choice.application_id, choice.programme_id, choice.programme_version_id, application_record.intake_id
      INTO source_application_id, source_programme_id, source_programme_version_id, source_intake_id
      FROM application_programme_choices choice
      JOIN applications application_record ON application_record.id = choice.application_id
     WHERE choice.id = NEW.programme_choice_id
       AND choice.deleted_at IS NULL
       AND application_record.deleted_at IS NULL;

    IF source_application_id IS NULL
       OR source_application_id <> NEW.application_id
       OR source_programme_id <> NEW.programme_id
       OR source_programme_version_id IS DISTINCT FROM NEW.programme_version_id
       OR source_intake_id <> NEW.intake_id THEN
        RAISE EXCEPTION 'Offer source does not match the application and programme snapshot';
    END IF;

    SELECT EXISTS (
        SELECT 1 FROM programme_choice_decisions decision
        WHERE decision.id = NEW.programme_choice_decision_id
          AND decision.application_id = NEW.application_id
          AND decision.programme_choice_id = NEW.programme_choice_id
          AND decision.decision = 'ADMIT'
          AND decision.deleted_at IS NULL
    ) INTO source_is_approved;
    IF NOT source_is_approved THEN
        RAISE EXCEPTION 'Direct offers require an admitted programme-choice decision';
    END IF;
    RETURN NEW;
END;
$$;
