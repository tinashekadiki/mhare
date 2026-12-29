-- Author: Tinashe K
CREATE TABLE application_number_defaults (
    id uuid PRIMARY KEY, prefix varchar(6) NOT NULL CHECK (prefix ~ '^[A-Z]{1,6}$'),
    sequence_digits integer NOT NULL CHECK (sequence_digits BETWEEN 1 AND 12),
    created_at timestamptz NOT NULL, updated_at timestamptz NOT NULL,
    created_by_user_id uuid, modified_by_user_id uuid, deleted_at timestamptz,
    deleted_by_user_id uuid, version bigint NOT NULL
);
CREATE UNIQUE INDEX uk_current_application_number_defaults
    ON application_number_defaults ((true)) WHERE deleted_at IS NULL;
CREATE TABLE application_number_defaults_aud (
    id uuid NOT NULL, rev integer NOT NULL REFERENCES revinfo(rev), revtype smallint,
    prefix varchar(6), sequence_digits integer, created_at timestamptz, updated_at timestamptz,
    created_by_user_id uuid, modified_by_user_id uuid, deleted_at timestamptz,
    deleted_by_user_id uuid, version bigint, PRIMARY KEY (id, rev)
);
INSERT INTO application_number_defaults (id, prefix, sequence_digits, created_at, updated_at, version)
VALUES (gen_random_uuid(), 'A', 5, now(), now(), 0);

-- Transactional sequence state only. Padding changes never reset a series.
CREATE TABLE application_number_counters (
    series varchar(8) PRIMARY KEY, last_value bigint NOT NULL CHECK (last_value > 0)
);
-- Reserve compatible legacy numbers, including withdrawn and soft-deleted records.
INSERT INTO application_number_counters (series, last_value)
SELECT parts[1], max(parts[2]::bigint)
FROM applications
CROSS JOIN LATERAL regexp_matches(application_number, '^([A-Z]{1,6}[0-9]{2})([0-9]{1,18})$') AS parts
GROUP BY parts[1] HAVING max(parts[2]::bigint) > 0;
