-- Author: Tinashe K
CREATE TABLE application_intake_movements (
 id uuid PRIMARY KEY, application_id uuid NOT NULL REFERENCES applications(id), request_id uuid NOT NULL,
 origin_intake_id uuid NOT NULL, destination_intake_id uuid NOT NULL, original_status varchar(30) NOT NULL,
 application_version bigint NOT NULL, actor_user_id uuid NOT NULL, reason varchar(1000) NOT NULL,
 moved_at timestamptz NOT NULL, fee_disposition varchar(40) NOT NULL, payment_reference varchar(100),
 created_at timestamptz NOT NULL, updated_at timestamptz NOT NULL, created_by_user_id uuid, modified_by_user_id uuid,
 deleted_at timestamptz, deleted_by_user_id uuid, version bigint NOT NULL DEFAULT 0, UNIQUE(application_id,request_id),
 CHECK(origin_intake_id<>destination_intake_id));
CREATE TABLE application_intake_movements_aud (
 id uuid NOT NULL, rev integer NOT NULL REFERENCES revinfo(rev), revtype smallint, application_id uuid,request_id uuid,
 origin_intake_id uuid, destination_intake_id uuid, original_status varchar(30),application_version bigint,
 actor_user_id uuid,reason varchar(1000),moved_at timestamptz,fee_disposition varchar(40),payment_reference varchar(100),
 created_at timestamptz,updated_at timestamptz,created_by_user_id uuid,modified_by_user_id uuid,deleted_at timestamptz,
 deleted_by_user_id uuid,PRIMARY KEY(id,rev));
ALTER TABLE application_programme_option_snapshots DROP CONSTRAINT uk_application_programme_option_snapshot;
CREATE UNIQUE INDEX uk_active_application_programme_option ON application_programme_option_snapshots(application_id,programme_id) WHERE deleted_at IS NULL;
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
               EXISTS (SELECT 1 FROM application_intake_movements movement JOIN applications a ON a.id=movement.application_id
                        WHERE movement.application_id=NEW.application_id AND movement.original_status='ACCEPTED'
                        AND movement.origin_intake_id=a.intake_id AND movement.application_version=a.version AND movement.deleted_at IS NULL) OR
               EXISTS (SELECT 1 FROM admission_decision_corrections correction JOIN applications a ON a.id=correction.application_id
                        WHERE correction.application_id=NEW.application_id AND correction.original_status='ACCEPTED' AND correction.state='APPLIED'
                          AND correction.application_version=a.version AND correction.deleted_at IS NULL)))))
    ) THEN
        RAISE EXCEPTION 'Invalid offer transition from % to %', OLD.status, NEW.status;
    END IF;
    RETURN NEW;
END;
$$;
