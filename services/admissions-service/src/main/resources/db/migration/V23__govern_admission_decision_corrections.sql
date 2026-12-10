-- Author: Tinashe K
CREATE TABLE admission_decision_corrections (
 id uuid PRIMARY KEY, application_id uuid NOT NULL REFERENCES applications(id), request_id uuid NOT NULL,
 original_status varchar(30) NOT NULL, application_version bigint NOT NULL, requested_by uuid NOT NULL,
 requested_at timestamptz NOT NULL, evidence varchar(1000) NOT NULL, state varchar(30) NOT NULL,
 decided_by uuid, decided_at timestamptz, decision_reason varchar(1000), sysadmin_decisions jsonb NOT NULL DEFAULT '{}',
 created_at timestamptz NOT NULL, updated_at timestamptz NOT NULL, created_by_user_id uuid, modified_by_user_id uuid,
 deleted_at timestamptz, deleted_by_user_id uuid, version bigint NOT NULL DEFAULT 0, UNIQUE(application_id, request_id),
 CHECK (state IN ('PENDING','APPLIED','REJECTED','AWAITING_REGISTRY')),
 CHECK ((state='PENDING' AND num_nonnulls(decided_by,decided_at,decision_reason)=0) OR
        (state<>'PENDING' AND num_nonnulls(decided_by,decided_at,decision_reason)=3)));
CREATE UNIQUE INDEX uk_admission_decision_correction_pending ON admission_decision_corrections(application_id)
 WHERE deleted_at IS NULL AND state IN ('PENDING','AWAITING_REGISTRY');
CREATE TABLE admission_decision_corrections_aud (
 id uuid NOT NULL, rev integer NOT NULL REFERENCES revinfo(rev), revtype smallint,
 application_id uuid, request_id uuid, original_status varchar(30), application_version bigint, requested_by uuid, requested_at timestamptz, evidence varchar(1000), state varchar(30), decided_by uuid, decided_at timestamptz, decision_reason varchar(1000), sysadmin_decisions jsonb, created_at timestamptz, updated_at timestamptz, created_by_user_id uuid, modified_by_user_id uuid, deleted_at timestamptz, deleted_by_user_id uuid, PRIMARY KEY(id, rev));
CREATE OR REPLACE FUNCTION public.validate_offer_transition() RETURNS trigger
    LANGUAGE plpgsql
    AS $$
BEGIN
    IF OLD.status = NEW.status THEN
        RETURN NEW;
    END IF;
    IF NOT (
        (OLD.status = 'DRAFT' AND NEW.status IN ('APPROVED', 'SENT', 'WITHDRAWN'))
        OR (OLD.status = 'APPROVED' AND NEW.status IN ('SENT', 'WITHDRAWN'))
        OR (OLD.status = 'SENT' AND NEW.status IN ('ACCEPTED', 'DECLINED', 'EXPIRED', 'WITHDRAWN'))
        OR (OLD.status = 'ACCEPTED' AND (NEW.status = 'CONVERTED' OR
          (NEW.status = 'WITHDRAWN' AND OLD.conversion_requested_at IS NULL
           AND (EXISTS (SELECT 1 FROM applications a WHERE a.id = NEW.application_id AND a.status = 'WITHDRAWN') OR
               EXISTS (SELECT 1 FROM admission_decision_corrections correction JOIN applications a ON a.id=correction.application_id
                        WHERE correction.application_id=NEW.application_id AND correction.original_status='ACCEPTED' AND correction.state='APPLIED'
                          AND correction.application_version=a.version AND correction.deleted_at IS NULL)))))
    ) THEN
        RAISE EXCEPTION 'Invalid offer transition from % to %', OLD.status, NEW.status;
    END IF;
    RETURN NEW;
END;
$$;
