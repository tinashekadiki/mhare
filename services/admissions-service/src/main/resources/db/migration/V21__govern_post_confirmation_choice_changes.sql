-- Author: Tinashe K
CREATE TABLE intake_choice_change_windows(id uuid PRIMARY KEY,intake_id uuid NOT NULL UNIQUE, opens_at timestamptz,closes_at timestamptz,reason varchar(1000) NOT NULL,created_at timestamptz NOT NULL,updated_at timestamptz NOT NULL,created_by_user_id uuid,modified_by_user_id uuid,deleted_at timestamptz,deleted_by_user_id uuid,version bigint NOT NULL DEFAULT 0,
 CHECK ((opens_at IS NULL AND closes_at IS NULL) OR (opens_at IS NOT NULL AND closes_at IS NOT NULL AND opens_at<closes_at)));
CREATE TABLE intake_choice_change_windows_aud(id uuid NOT NULL,rev integer NOT NULL REFERENCES revinfo(rev),revtype smallint,intake_id uuid,opens_at timestamptz,closes_at timestamptz,reason varchar(1000),created_at timestamptz,updated_at timestamptz,created_by_user_id uuid,modified_by_user_id uuid,deleted_at timestamptz,deleted_by_user_id uuid,PRIMARY KEY(id,rev));
CREATE TABLE application_choice_changes(id uuid PRIMARY KEY,application_id uuid NOT NULL REFERENCES applications(id), request_id uuid NOT NULL,
 original_choices jsonb NOT NULL,requested_choices jsonb NOT NULL,request_reason varchar(1000) NOT NULL,requested_by uuid NOT NULL,requested_at timestamptz NOT NULL,
 outcome varchar(16) NOT NULL CHECK(outcome IN ('PENDING','APPROVED','REJECTED')),decision_reason varchar(1000),decided_by uuid,decided_at timestamptz,created_at timestamptz NOT NULL,updated_at timestamptz NOT NULL,created_by_user_id uuid,modified_by_user_id uuid,deleted_at timestamptz,deleted_by_user_id uuid,version bigint NOT NULL DEFAULT 0,UNIQUE(application_id,request_id),
 CHECK((outcome='PENDING' AND num_nonnulls(decision_reason,decided_by,decided_at)=0) OR (outcome<>'PENDING' AND num_nonnulls(decision_reason,decided_by,decided_at)=3)));
CREATE UNIQUE INDEX uk_application_choice_change_pending ON application_choice_changes(application_id) WHERE outcome='PENDING' AND deleted_at IS NULL;
CREATE TABLE application_choice_changes_aud(id uuid NOT NULL,rev integer NOT NULL REFERENCES revinfo(rev),revtype smallint,application_id uuid,request_id uuid,original_choices jsonb,requested_choices jsonb,
 request_reason varchar(1000),requested_by uuid,requested_at timestamptz,outcome varchar(16),decision_reason varchar(1000),decided_by uuid,decided_at timestamptz,created_at timestamptz,updated_at timestamptz,created_by_user_id uuid,modified_by_user_id uuid,deleted_at timestamptz,deleted_by_user_id uuid,PRIMARY KEY(id,rev));
ALTER TABLE application_programme_choices ADD COLUMN choice_change_id uuid REFERENCES application_choice_changes(id);
ALTER TABLE application_programme_choices_aud ADD COLUMN choice_change_id uuid;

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
       AND NOT governed_reassignment_insert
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
