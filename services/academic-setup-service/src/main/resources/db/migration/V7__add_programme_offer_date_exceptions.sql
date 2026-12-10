-- Author: Tinashe K
CREATE TABLE intake_programme_offer_dates (
 id uuid PRIMARY KEY, intake_id uuid NOT NULL REFERENCES intakes(id), programme_id uuid NOT NULL REFERENCES programmes(id),
 registration_date date, orientation_date date, commencement_date date, change_reason varchar(1000) NOT NULL,
 created_at timestamptz NOT NULL, updated_at timestamptz NOT NULL, created_by_user_id uuid, modified_by_user_id uuid,
 deleted_at timestamptz, deleted_by_user_id uuid, version bigint NOT NULL DEFAULT 0,
 CHECK(num_nonnulls(registration_date,orientation_date,commencement_date)>0));
CREATE UNIQUE INDEX uk_intake_programme_offer_dates ON intake_programme_offer_dates(intake_id,programme_id) WHERE deleted_at IS NULL;
CREATE TABLE intake_programme_offer_dates_aud (
 id uuid NOT NULL, rev integer NOT NULL REFERENCES revinfo(rev), revtype smallint,
 intake_id uuid, programme_id uuid, registration_date date,orientation_date date,commencement_date date,change_reason varchar(1000),
 created_at timestamptz,updated_at timestamptz,created_by_user_id uuid,modified_by_user_id uuid,deleted_at timestamptz,deleted_by_user_id uuid,version bigint,
 PRIMARY KEY(id,rev));
