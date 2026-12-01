-- Author: Tinashe K

ALTER TABLE application_programme_choices
    ADD COLUMN choice_source varchar(30) NOT NULL DEFAULT 'APPLICANT_CHOICE';

ALTER TABLE application_programme_choices
    ADD CONSTRAINT ck_application_programme_choice_source
        CHECK (choice_source IN ('APPLICANT_CHOICE', 'ADMISSIONS_REASSIGNMENT'));

ALTER TABLE application_programme_choices_aud
    ADD COLUMN choice_source varchar(30);

CREATE TABLE programme_reassignment_events (
    id uuid NOT NULL,
    application_id uuid NOT NULL,
    rejected_programme_choice_id uuid NOT NULL,
    selected_programme_choice_id uuid,
    outcome varchar(40) NOT NULL,
    evidence_json jsonb NOT NULL,
    routed_by_user_id uuid NOT NULL,
    routed_at timestamp with time zone NOT NULL,
    created_at timestamp with time zone NOT NULL,
    updated_at timestamp with time zone NOT NULL,
    created_by_user_id uuid,
    modified_by_user_id uuid,
    deleted_at timestamp with time zone,
    deleted_by_user_id uuid,
    version bigint NOT NULL,
    CONSTRAINT programme_reassignment_events_pkey PRIMARY KEY (id),
    CONSTRAINT fk_programme_reassignment_event_application
        FOREIGN KEY (application_id) REFERENCES applications(id),
    CONSTRAINT fk_programme_reassignment_event_rejected_choice
        FOREIGN KEY (rejected_programme_choice_id) REFERENCES application_programme_choices(id),
    CONSTRAINT fk_programme_reassignment_event_selected_choice
        FOREIGN KEY (selected_programme_choice_id) REFERENCES application_programme_choices(id),
    CONSTRAINT ck_programme_reassignment_event_outcome
        CHECK (outcome IN ('LOWER_PREFERENCE', 'INSTITUTION_ALTERNATIVE', 'APPLICATION_REJECTED')),
    CONSTRAINT ck_programme_reassignment_event_selected_choice
        CHECK (
            (outcome = 'APPLICATION_REJECTED' AND selected_programme_choice_id IS NULL)
            OR
            (outcome IN ('LOWER_PREFERENCE', 'INSTITUTION_ALTERNATIVE')
                AND selected_programme_choice_id IS NOT NULL)
        )
);

CREATE INDEX idx_programme_reassignment_events_application
    ON programme_reassignment_events(application_id, routed_at DESC)
    WHERE deleted_at IS NULL;

CREATE TABLE programme_reassignment_events_aud (
    id uuid NOT NULL,
    rev integer NOT NULL,
    revtype smallint,
    application_id uuid,
    rejected_programme_choice_id uuid,
    selected_programme_choice_id uuid,
    outcome varchar(40),
    evidence_json jsonb,
    routed_by_user_id uuid,
    routed_at timestamp with time zone,
    created_at timestamp with time zone,
    updated_at timestamp with time zone,
    created_by_user_id uuid,
    modified_by_user_id uuid,
    deleted_at timestamp with time zone,
    deleted_by_user_id uuid,
    version bigint,
    CONSTRAINT programme_reassignment_events_aud_pkey PRIMARY KEY (id, rev),
    CONSTRAINT fk_programme_reassignment_events_aud_rev FOREIGN KEY (rev) REFERENCES revinfo(rev)
);

CREATE OR REPLACE FUNCTION public.enforce_application_programme_choice_governance() RETURNS trigger
    LANGUAGE plpgsql
    AS $$
DECLARE
    application_status varchar(30);
    maximum_choices integer;
    capture_snapshot_changed boolean;
    governed_reassignment_insert boolean;
BEGIN
    SELECT application.status, application.maximum_programme_choices
      INTO application_status, maximum_choices
      FROM applications application
     WHERE application.id = NEW.application_id
       AND application.deleted_at IS NULL;

    IF application_status IS NULL THEN
        RAISE EXCEPTION 'Application is unavailable for programme choice governance.';
    END IF;

    governed_reassignment_insert :=
        TG_OP = 'INSERT'
        AND NEW.choice_source = 'ADMISSIONS_REASSIGNMENT'
        AND NEW.choice_status = 'ELIGIBLE'
        AND application_status = 'UNDER_ACADEMIC_REVIEW';

    capture_snapshot_changed := TG_OP = 'INSERT' OR (
        OLD.application_id IS DISTINCT FROM NEW.application_id
        OR OLD.programme_id IS DISTINCT FROM NEW.programme_id
        OR OLD.programme_version_id IS DISTINCT FROM NEW.programme_version_id
        OR OLD.programme_code IS DISTINCT FROM NEW.programme_code
        OR OLD.programme_name IS DISTINCT FROM NEW.programme_name
        OR OLD.award_name IS DISTINCT FROM NEW.award_name
        OR OLD.owning_academic_unit_id IS DISTINCT FROM NEW.owning_academic_unit_id
        OR OLD.owning_academic_unit_name IS DISTINCT FROM NEW.owning_academic_unit_name
        OR OLD.programme_version_code IS DISTINCT FROM NEW.programme_version_code
        OR OLD.catalogue_snapshot_status IS DISTINCT FROM NEW.catalogue_snapshot_status
        OR OLD.choice_rank IS DISTINCT FROM NEW.choice_rank
        OR OLD.choice_source IS DISTINCT FROM NEW.choice_source
    );

    IF capture_snapshot_changed
       AND application_status <> 'DRAFT'
       AND NOT governed_reassignment_insert THEN
        RAISE EXCEPTION 'Programme choice capture snapshots can only change while the application is in DRAFT status.';
    END IF;
    IF NEW.choice_rank < 1
       OR (NEW.choice_source = 'APPLICANT_CHOICE' AND NEW.choice_rank > maximum_choices) THEN
        RAISE EXCEPTION 'Programme choice rank % exceeds the configured intake maximum of %.', NEW.choice_rank, maximum_choices;
    END IF;

    IF TG_OP = 'UPDATE'
       AND OLD.choice_status IS DISTINCT FROM NEW.choice_status
       AND NOT (
           (OLD.choice_status = 'PENDING' AND NEW.choice_status IN ('ELIGIBLE', 'CONDITIONALLY_ELIGIBLE', 'INELIGIBLE', 'REQUIRES_REVIEW', 'REJECTED'))
           OR (OLD.choice_status = 'REQUIRES_REVIEW' AND NEW.choice_status IN ('ELIGIBLE', 'CONDITIONALLY_ELIGIBLE', 'INELIGIBLE', 'REJECTED'))
           OR (OLD.choice_status = 'INELIGIBLE' AND NEW.choice_status IN ('ELIGIBLE', 'CONDITIONALLY_ELIGIBLE', 'REQUIRES_REVIEW'))
           OR (OLD.choice_status IN ('ELIGIBLE', 'CONDITIONALLY_ELIGIBLE') AND NEW.choice_status IN ('INELIGIBLE', 'REQUIRES_REVIEW', 'UNDER_ACADEMIC_REVIEW', 'REJECTED'))
           OR (OLD.choice_status = 'UNDER_ACADEMIC_REVIEW' AND NEW.choice_status IN ('ADMITTED', 'REJECTED'))
           OR (OLD.choice_status = 'ADMITTED' AND NEW.choice_status = 'OFFERED')
           OR (OLD.choice_status = 'OFFERED' AND NEW.choice_status IN ('ADMITTED', 'CONVERTED', 'REJECTED'))
       ) THEN
        RAISE EXCEPTION 'Invalid programme choice transition from % to %.', OLD.choice_status, NEW.choice_status;
    END IF;
    RETURN NEW;
END;
$$;
