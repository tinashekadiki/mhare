-- Author: Tinashe K
CREATE TABLE applicant_school_attendance (
    id uuid PRIMARY KEY, application_id uuid NOT NULL REFERENCES applications(id),
    school_name varchar(200) NOT NULL, country_code varchar(2) NOT NULL,
    started_on date NOT NULL, ended_on date,
    created_at timestamptz NOT NULL, updated_at timestamptz NOT NULL,
    created_by_user_id uuid, modified_by_user_id uuid, deleted_at timestamptz,
    deleted_by_user_id uuid, version bigint NOT NULL,
    CHECK (ended_on IS NULL OR ended_on >= started_on),
    CHECK (country_code ~ '^[A-Z]{2}$')
);
CREATE INDEX ix_school_attendance_application ON applicant_school_attendance(application_id) WHERE deleted_at IS NULL;
CREATE TABLE applicant_school_attendance_aud (
    id uuid NOT NULL, rev integer NOT NULL REFERENCES revinfo(rev), revtype smallint,
    application_id uuid, school_name varchar(200), country_code varchar(2), started_on date, ended_on date,
    created_at timestamptz, updated_at timestamptz, created_by_user_id uuid, modified_by_user_id uuid,
    deleted_at timestamptz, deleted_by_user_id uuid, version bigint, PRIMARY KEY(id, rev)
);
