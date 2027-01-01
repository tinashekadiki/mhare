-- Author: Tinashe K
-- ADR-0034 (revised): every undecided programme is in faculty selection at once, an Admissions
-- assignment leaves the other programmes open, and a rejection can be reversed. Preserves every
-- other V41 guard. Reviews and decisions are unique per programme only while active, so a
-- reversed programme receives a fresh review and decision while the originals stay in history.
ALTER TABLE academic_reviews DROP CONSTRAINT uk_academic_review_application_choice;
CREATE UNIQUE INDEX uk_academic_review_application_choice
    ON academic_reviews (application_id, programme_choice_id) WHERE deleted_at IS NULL;
ALTER TABLE programme_choice_decisions DROP CONSTRAINT uk_programme_choice_decision_choice;
CREATE UNIQUE INDEX uk_programme_choice_decision_choice
    ON programme_choice_decisions (programme_choice_id) WHERE deleted_at IS NULL;

ALTER TABLE programme_reassignment_events
    DROP CONSTRAINT ck_programme_reassignment_event_outcome,
    DROP CONSTRAINT ck_programme_reassignment_event_selected_choice;
ALTER TABLE programme_reassignment_events
    ADD CONSTRAINT ck_programme_reassignment_event_outcome
        CHECK (outcome IN ('LOWER_PREFERENCE', 'INSTITUTION_ALTERNATIVE', 'APPLICATION_REJECTED',
                           'ADMISSIONS_ASSIGNMENT', 'REJECTION_REVERSED')),
    ADD CONSTRAINT ck_programme_reassignment_event_selected_choice
        CHECK (
            (outcome = 'APPLICATION_REJECTED' AND selected_programme_choice_id IS NULL)
            OR
            (outcome IN ('LOWER_PREFERENCE', 'INSTITUTION_ALTERNATIVE', 'ADMISSIONS_ASSIGNMENT',
                         'REJECTION_REVERSED')
                AND selected_programme_choice_id IS NOT NULL)
        );

CREATE OR REPLACE FUNCTION public.enforce_application_programme_choice_governance() RETURNS trigger
    LANGUAGE plpgsql
    AS $$
DECLARE
    application_status varchar(30);
    maximum_choices integer;
    capture_snapshot_changed boolean;
    governed_reassignment_insert boolean;
    governed_assignment_insert boolean;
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

    -- ADR-0034: an Admissions assignment joins the other open programmes.
    governed_assignment_insert :=
        TG_OP = 'INSERT'
        AND NEW.choice_source = 'ADMISSIONS_REASSIGNMENT'
        AND NEW.choice_status = 'PENDING'
        AND application_status IN ('SUBMITTED', 'PAYMENT_PENDING', 'UNDER_REVIEW', 'INCOMPLETE',
                                   'ELIGIBLE', 'NOT_ELIGIBLE', 'UNDER_ACADEMIC_REVIEW', 'REJECTED')
        AND NOT EXISTS (
            SELECT 1 FROM application_programme_choices other
             WHERE other.application_id = NEW.application_id
               AND other.deleted_at IS NULL
               AND other.choice_status IN ('ADMITTED', 'OFFERED', 'CONVERTED'));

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
       AND NOT governed_reassignment_insert
       AND NOT governed_assignment_insert
       AND NOT (TG_OP='INSERT' AND NEW.choice_source='APPLICANT_CHOICE' AND NEW.choice_status='PENDING'
           AND application_status='UNDER_REVIEW' AND EXISTS (
               SELECT 1 FROM application_choice_changes change
               WHERE change.id=NEW.choice_change_id AND change.application_id=NEW.application_id
                 AND change.outcome='APPROVED' AND change.deleted_at IS NULL
                 AND (change.requested_choices -> (NEW.choice_rank-1) ->> 'programmeId')=NEW.programme_id::text)) THEN
        RAISE EXCEPTION 'Programme choice capture snapshots can only change while the application is in DRAFT status.';
    END IF;
    IF NEW.choice_rank < 1
       OR (NEW.choice_source = 'APPLICANT_CHOICE' AND NEW.choice_rank > maximum_choices) THEN
        RAISE EXCEPTION 'Programme choice rank % exceeds the configured intake maximum of %.', NEW.choice_rank, maximum_choices;
    END IF;

    IF TG_OP = 'UPDATE'
       AND OLD.choice_status IS DISTINCT FROM NEW.choice_status
       AND NOT (
           (OLD.choice_status IN ('PENDING', 'REQUIRES_REVIEW', 'INELIGIBLE')
            AND NEW.choice_status = 'UNDER_ACADEMIC_REVIEW'
            AND NEW.choice_source = 'APPLICANT_CHOICE'
            AND application_status IN ('UNDER_REVIEW', 'ELIGIBLE', 'NOT_ELIGIBLE', 'UNDER_ACADEMIC_REVIEW')
            AND EXISTS (SELECT 1 FROM applications a WHERE a.id = NEW.application_id
                        AND a.verified_at IS NOT NULL
                        AND (NOT a.payment_required OR a.payment_confirmed_at IS NOT NULL
                             OR a.payment_override_by_user_id IS NOT NULL)))
           OR (OLD.choice_status = 'PENDING'
               AND NEW.choice_status = 'UNDER_ACADEMIC_REVIEW'
               AND NEW.choice_source = 'ADMISSIONS_REASSIGNMENT'
               AND application_status IN ('UNDER_REVIEW', 'ELIGIBLE', 'NOT_ELIGIBLE',
                                          'UNDER_ACADEMIC_REVIEW', 'REJECTED')
               AND EXISTS (SELECT 1 FROM applications a WHERE a.id = NEW.application_id
                           AND a.verified_at IS NOT NULL
                           AND (NOT a.payment_required OR a.payment_confirmed_at IS NOT NULL
                                OR a.payment_override_by_user_id IS NOT NULL))
               AND NOT EXISTS (SELECT 1 FROM application_programme_choices other
                               WHERE other.application_id = NEW.application_id
                                 AND other.id <> NEW.id
                                 AND other.deleted_at IS NULL
                                 AND other.choice_status IN ('ADMITTED', 'OFFERED', 'CONVERTED')))
           -- ADR-0034: a reversed rejection reopens the programme once its decision is retired.
           OR (OLD.choice_status = 'REJECTED'
               AND NEW.choice_status = 'UNDER_ACADEMIC_REVIEW'
               AND application_status IN ('UNDER_ACADEMIC_REVIEW', 'REJECTED')
               AND EXISTS (SELECT 1 FROM applications a WHERE a.id = NEW.application_id
                           AND a.verified_at IS NOT NULL
                           AND (NOT a.payment_required OR a.payment_confirmed_at IS NOT NULL
                                OR a.payment_override_by_user_id IS NOT NULL))
               AND NOT EXISTS (SELECT 1 FROM programme_choice_decisions d
                               WHERE d.programme_choice_id = NEW.id AND d.deleted_at IS NULL)
               AND NOT EXISTS (SELECT 1 FROM application_programme_choices other
                               WHERE other.application_id = NEW.application_id
                                 AND other.id <> NEW.id
                                 AND other.deleted_at IS NULL
                                 AND other.choice_status IN ('ADMITTED', 'OFFERED', 'CONVERTED')))
           OR (OLD.choice_status = 'PENDING' AND NEW.choice_status IN ('ELIGIBLE', 'CONDITIONALLY_ELIGIBLE', 'INELIGIBLE', 'REQUIRES_REVIEW', 'REJECTED'))
           OR (OLD.choice_status = 'REQUIRES_REVIEW' AND NEW.choice_status IN ('ELIGIBLE', 'CONDITIONALLY_ELIGIBLE', 'INELIGIBLE', 'REJECTED'))
           OR (OLD.choice_status = 'INELIGIBLE' AND NEW.choice_status IN ('ELIGIBLE', 'CONDITIONALLY_ELIGIBLE', 'REQUIRES_REVIEW', 'REJECTED'))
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
