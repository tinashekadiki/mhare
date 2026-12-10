-- Author: Tinashe K
CREATE TABLE returning_student_reviews (
 id uuid PRIMARY KEY, offer_id uuid NOT NULL UNIQUE, accepted_offer jsonb NOT NULL, matched_student_number varchar(40),
 review_reason varchar(1000), verified_by uuid, verified_at timestamptz,
 created_at timestamptz NOT NULL, updated_at timestamptz NOT NULL, created_by_user_id uuid, modified_by_user_id uuid,
 deleted_at timestamptz, deleted_by_user_id uuid, version bigint NOT NULL DEFAULT 0,
 CHECK (num_nonnulls(matched_student_number,review_reason,verified_by,verified_at) IN (0,4))
);
CREATE TABLE returning_student_reviews_aud (
 id uuid NOT NULL, rev integer NOT NULL REFERENCES revinfo(rev), revtype smallint, offer_id uuid,accepted_offer jsonb,
 matched_student_number varchar(40),review_reason varchar(1000),verified_by uuid,verified_at timestamptz,
 created_at timestamptz,updated_at timestamptz,created_by_user_id uuid,modified_by_user_id uuid,deleted_at timestamptz,deleted_by_user_id uuid,
 PRIMARY KEY(id,rev)
);
