-- Author: Tinashe K
CREATE TABLE student_number_reservations (
    id uuid PRIMARY KEY,
    user_id uuid NOT NULL UNIQUE,
    source_offer_id uuid NOT NULL UNIQUE,
    student_number varchar(40) NOT NULL UNIQUE,
    created_at timestamptz NOT NULL, updated_at timestamptz NOT NULL,
    created_by_user_id uuid, modified_by_user_id uuid, deleted_at timestamptz,
    deleted_by_user_id uuid, version bigint NOT NULL DEFAULT 0
);

CREATE TABLE student_number_reservations_aud (
    id uuid NOT NULL, rev integer NOT NULL REFERENCES revinfo(rev), revtype smallint,
    user_id uuid, source_offer_id uuid, student_number varchar(40),
    created_at timestamptz, updated_at timestamptz,
    created_by_user_id uuid, modified_by_user_id uuid, deleted_at timestamptz,
    deleted_by_user_id uuid, PRIMARY KEY (id, rev)
);
