-- Author: Tinashe K
-- Keep existing programme mappings as explicit inclusions. Rules reference Academic Setup IDs.
ALTER TABLE application_types ADD COLUMN route_revision bigint NOT NULL DEFAULT 0;
ALTER TABLE application_types_aud ADD COLUMN route_revision bigint;

CREATE TABLE application_type_programme_rules (
    id uuid PRIMARY KEY,
    application_type_id uuid NOT NULL REFERENCES application_types(id),
    rule_kind varchar(32) NOT NULL CHECK (rule_kind IN
        ('PROGRAMME_LEVEL', 'PROGRAMME_TYPE', 'ACADEMIC_UNIT', 'EXCLUDE_PROGRAMME')),
    target_id uuid NOT NULL,
    created_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL,
    created_by_user_id uuid,
    modified_by_user_id uuid,
    deleted_at timestamptz,
    deleted_by_user_id uuid,
    version bigint NOT NULL DEFAULT 0
);

CREATE UNIQUE INDEX uk_current_application_type_programme_rule
    ON application_type_programme_rules(application_type_id, rule_kind, target_id)
    WHERE deleted_at IS NULL;

CREATE TABLE application_type_programme_rules_aud (
    id uuid NOT NULL,
    rev integer NOT NULL REFERENCES revinfo(rev),
    revtype smallint,
    application_type_id uuid,
    rule_kind varchar(32),
    target_id uuid,
    created_at timestamptz,
    updated_at timestamptz,
    created_by_user_id uuid,
    modified_by_user_id uuid,
    deleted_at timestamptz,
    deleted_by_user_id uuid,
    PRIMARY KEY (id, rev)
);
