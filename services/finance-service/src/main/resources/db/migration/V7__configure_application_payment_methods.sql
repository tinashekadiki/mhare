-- Author: Tinashe K
CREATE TABLE application_payment_defaults (
 id uuid PRIMARY KEY, iveri boolean NOT NULL, ecocash boolean NOT NULL,
 created_at timestamptz NOT NULL, updated_at timestamptz NOT NULL,
 created_by_user_id uuid, modified_by_user_id uuid, deleted_at timestamptz, deleted_by_user_id uuid,
 version bigint NOT NULL
);
CREATE UNIQUE INDEX uk_current_application_payment_defaults ON application_payment_defaults ((true)) WHERE deleted_at IS NULL;
CREATE TABLE application_payment_defaults_aud (
 id uuid NOT NULL, rev integer NOT NULL REFERENCES revinfo(rev), revtype smallint, iveri boolean, ecocash boolean,
 created_at timestamptz, updated_at timestamptz, created_by_user_id uuid, modified_by_user_id uuid,
 deleted_at timestamptz, deleted_by_user_id uuid, version bigint, PRIMARY KEY(id, rev)
);
-- Continue to offer methods that are enabled and fully configured on this installation.
INSERT INTO application_payment_defaults (id, iveri, ecocash, created_at, updated_at, version)
VALUES (gen_random_uuid(), true, true, now(), now(), 0);
