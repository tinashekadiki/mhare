-- Author: Tinashe K
-- Govern registration timing, limits, and independently approved rule overrides.

CREATE TABLE registration_windows (
    id uuid PRIMARY KEY,
    code varchar(80) NOT NULL,
    name varchar(200) NOT NULL,
    academic_period_id uuid NOT NULL,
    window_type varchar(20) NOT NULL,
    opens_at timestamptz NOT NULL,
    closes_at timestamptz NOT NULL,
    status varchar(20) NOT NULL,
    programme_level_id uuid,
    academic_unit_id uuid,
    programme_id uuid,
    student_type_code varchar(30),
    study_stage integer,
    minimum_module_count integer,
    maximum_module_count integer,
    minimum_credits numeric(8,2),
    maximum_credits numeric(8,2),
    rule_configuration_json jsonb NOT NULL DEFAULT '{}'::jsonb,
    requested_by_user_id uuid NOT NULL,
    requested_at timestamptz NOT NULL,
    approved_by_user_id uuid,
    approved_at timestamptz,
    approval_reason varchar(1000),
    retired_by_user_id uuid,
    retired_at timestamptz,
    retirement_reason varchar(1000),
    created_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL,
    created_by_user_id uuid,
    modified_by_user_id uuid,
    deleted_at timestamptz,
    deleted_by_user_id uuid,
    version bigint NOT NULL DEFAULT 0,
    CONSTRAINT uk_registration_windows_code UNIQUE (code),
    CONSTRAINT ck_registration_windows_type CHECK (window_type IN ('NORMAL', 'LATE', 'ADD_DROP', 'AMENDMENT')),
    CONSTRAINT ck_registration_windows_status CHECK (status IN ('DRAFT', 'ACTIVE', 'RETIRED')),
    CONSTRAINT ck_registration_windows_dates CHECK (closes_at > opens_at),
    CONSTRAINT ck_registration_windows_stage CHECK (study_stage IS NULL OR study_stage > 0),
    CONSTRAINT ck_registration_windows_module_limits CHECK (
        (minimum_module_count IS NULL OR minimum_module_count >= 0)
        AND (maximum_module_count IS NULL OR maximum_module_count > 0)
        AND (minimum_module_count IS NULL OR maximum_module_count IS NULL OR maximum_module_count >= minimum_module_count)
    ),
    CONSTRAINT ck_registration_windows_credit_limits CHECK (
        (minimum_credits IS NULL OR minimum_credits >= 0)
        AND (maximum_credits IS NULL OR maximum_credits > 0)
        AND (minimum_credits IS NULL OR maximum_credits IS NULL OR maximum_credits >= minimum_credits)
    ),
    CONSTRAINT ck_registration_windows_student_type CHECK (
        student_type_code IS NULL OR student_type_code IN (
            'REGULAR', 'PART_TIME', 'BLOCK_RELEASE', 'DISTANCE', 'OCCASIONAL', 'WINTER_SCHOOL', 'EXCHANGE'
        )
    ),
    CONSTRAINT ck_registration_windows_approval CHECK (
        (status = 'DRAFT' AND approved_by_user_id IS NULL AND approved_at IS NULL AND approval_reason IS NULL
            AND retired_by_user_id IS NULL AND retired_at IS NULL AND retirement_reason IS NULL)
        OR (status = 'ACTIVE' AND approved_by_user_id IS NOT NULL AND approved_at IS NOT NULL
            AND length(trim(approval_reason)) > 0 AND retired_by_user_id IS NULL AND retired_at IS NULL
            AND retirement_reason IS NULL)
        OR (status = 'RETIRED' AND approved_by_user_id IS NOT NULL AND approved_at IS NOT NULL
            AND length(trim(approval_reason)) > 0 AND retired_by_user_id IS NOT NULL AND retired_at IS NOT NULL
            AND length(trim(retirement_reason)) > 0)
    ),
    CONSTRAINT ck_registration_windows_maker_checker CHECK (
        approved_by_user_id IS NULL OR approved_by_user_id <> requested_by_user_id
    )
);

CREATE INDEX idx_registration_windows_resolution
    ON registration_windows (academic_period_id, window_type, status, opens_at, closes_at)
    WHERE deleted_at IS NULL;

CREATE TABLE registration_windows_aud (
    id uuid NOT NULL,
    rev integer NOT NULL REFERENCES revinfo(rev),
    revtype smallint,
    code varchar(80), name varchar(200), academic_period_id uuid, window_type varchar(20),
    opens_at timestamptz, closes_at timestamptz, status varchar(20), programme_level_id uuid,
    academic_unit_id uuid, programme_id uuid, student_type_code varchar(30), study_stage integer,
    minimum_module_count integer, maximum_module_count integer, minimum_credits numeric(8,2),
    maximum_credits numeric(8,2), rule_configuration_json jsonb, requested_by_user_id uuid,
    requested_at timestamptz, approved_by_user_id uuid, approved_at timestamptz,
    approval_reason varchar(1000), retired_by_user_id uuid, retired_at timestamptz,
    retirement_reason varchar(1000), created_at timestamptz, updated_at timestamptz,
    created_by_user_id uuid, modified_by_user_id uuid, deleted_at timestamptz,
    deleted_by_user_id uuid, version bigint,
    PRIMARY KEY (id, rev)
);

CREATE TABLE registration_overrides (
    id uuid PRIMARY KEY,
    student_id uuid NOT NULL REFERENCES students(id),
    programme_enrolment_id uuid NOT NULL REFERENCES student_programme_enrolments(id),
    academic_period_id uuid NOT NULL,
    rule_code varchar(80) NOT NULL,
    module_id uuid,
    scope_type varchar(30) NOT NULL,
    scope_id uuid,
    valid_from timestamptz NOT NULL,
    valid_until timestamptz NOT NULL,
    maximum_uses integer NOT NULL DEFAULT 1,
    consumed_uses integer NOT NULL DEFAULT 0,
    status varchar(20) NOT NULL,
    request_reason varchar(1000) NOT NULL,
    evidence_json jsonb NOT NULL DEFAULT '{}'::jsonb,
    requested_by_user_id uuid NOT NULL,
    requested_at timestamptz NOT NULL,
    decided_by_user_id uuid,
    decided_at timestamptz,
    decision_reason varchar(1000),
    last_consumed_at timestamptz,
    last_consumed_by_user_id uuid,
    created_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL,
    created_by_user_id uuid,
    modified_by_user_id uuid,
    deleted_at timestamptz,
    deleted_by_user_id uuid,
    version bigint NOT NULL DEFAULT 0,
    CONSTRAINT ck_registration_overrides_rule CHECK (length(trim(rule_code)) > 0),
    CONSTRAINT ck_registration_overrides_scope CHECK (
        scope_type IN ('REGISTRATION', 'MODULE', 'RULE')
        AND ((scope_type = 'REGISTRATION' AND scope_id IS NULL)
             OR (scope_type <> 'REGISTRATION' AND scope_id IS NOT NULL))
        AND ((scope_type = 'MODULE' AND module_id IS NOT NULL AND module_id = scope_id)
             OR scope_type <> 'MODULE')
    ),
    CONSTRAINT ck_registration_overrides_dates CHECK (valid_until > valid_from),
    CONSTRAINT ck_registration_overrides_usage CHECK (
        maximum_uses > 0 AND consumed_uses >= 0 AND consumed_uses <= maximum_uses
        AND ((consumed_uses = 0 AND last_consumed_at IS NULL AND last_consumed_by_user_id IS NULL)
             OR (consumed_uses > 0 AND last_consumed_at IS NOT NULL AND last_consumed_by_user_id IS NOT NULL))
    ),
    CONSTRAINT ck_registration_overrides_status CHECK (status IN ('REQUESTED', 'APPROVED', 'REJECTED', 'EXPIRED', 'CONSUMED', 'REVOKED')),
    CONSTRAINT ck_registration_overrides_decision CHECK (
        (status = 'REQUESTED' AND decided_by_user_id IS NULL AND decided_at IS NULL AND decision_reason IS NULL)
        OR (status <> 'REQUESTED' AND decided_by_user_id IS NOT NULL AND decided_at IS NOT NULL
            AND length(trim(decision_reason)) > 0)
    ),
    CONSTRAINT ck_registration_overrides_maker_checker CHECK (
        decided_by_user_id IS NULL OR decided_by_user_id <> requested_by_user_id
    )
);

CREATE INDEX idx_registration_overrides_resolution
    ON registration_overrides (student_id, programme_enrolment_id, academic_period_id, rule_code, status, valid_from, valid_until)
    WHERE deleted_at IS NULL;

CREATE TABLE registration_overrides_aud (
    id uuid NOT NULL,
    rev integer NOT NULL REFERENCES revinfo(rev),
    revtype smallint,
    student_id uuid, programme_enrolment_id uuid, academic_period_id uuid, rule_code varchar(80),
    module_id uuid, scope_type varchar(30), scope_id uuid, valid_from timestamptz,
    valid_until timestamptz, maximum_uses integer, consumed_uses integer, status varchar(20),
    request_reason varchar(1000), evidence_json jsonb, requested_by_user_id uuid,
    requested_at timestamptz, decided_by_user_id uuid, decided_at timestamptz,
    decision_reason varchar(1000), last_consumed_at timestamptz,
    last_consumed_by_user_id uuid, created_at timestamptz, updated_at timestamptz,
    created_by_user_id uuid, modified_by_user_id uuid, deleted_at timestamptz,
    deleted_by_user_id uuid, version bigint,
    PRIMARY KEY (id, rev)
);

ALTER TABLE registration_sessions
    ADD COLUMN registration_window_id uuid REFERENCES registration_windows(id),
    ADD COLUMN registration_window_code varchar(80),
    ADD COLUMN registration_window_type varchar(20),
    ADD COLUMN registration_window_opens_at timestamptz,
    ADD COLUMN registration_window_closes_at timestamptz,
    ADD COLUMN window_override_id uuid REFERENCES registration_overrides(id),
    ADD COLUMN completion_policy_checked_at timestamptz,
    ADD COLUMN late_registration boolean NOT NULL DEFAULT false;

ALTER TABLE registration_sessions
    ADD CONSTRAINT ck_registration_session_window_snapshot CHECK (
        (registration_window_id IS NULL AND registration_window_code IS NULL AND registration_window_type IS NULL
            AND registration_window_opens_at IS NULL AND registration_window_closes_at IS NULL)
        OR (registration_window_id IS NOT NULL AND length(trim(registration_window_code)) > 0
            AND registration_window_type IN ('NORMAL', 'LATE') AND registration_window_opens_at IS NOT NULL
            AND registration_window_closes_at IS NOT NULL
            AND registration_window_closes_at > registration_window_opens_at)
    ),
    ADD CONSTRAINT ck_registration_session_policy_evidence CHECK (
        completion_policy_checked_at IS NULL OR registration_window_id IS NOT NULL OR window_override_id IS NOT NULL
    );

ALTER TABLE registration_sessions_aud
    ADD COLUMN registration_window_id uuid,
    ADD COLUMN registration_window_code varchar(80),
    ADD COLUMN registration_window_type varchar(20),
    ADD COLUMN registration_window_opens_at timestamptz,
    ADD COLUMN registration_window_closes_at timestamptz,
    ADD COLUMN window_override_id uuid,
    ADD COLUMN completion_policy_checked_at timestamptz,
    ADD COLUMN late_registration boolean;

CREATE OR REPLACE FUNCTION enforce_registration_override_student_enrolment() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM student_programme_enrolments enrolment
        WHERE enrolment.id = NEW.programme_enrolment_id
          AND enrolment.student_id = NEW.student_id
          AND enrolment.deleted_at IS NULL
    ) THEN
        RAISE EXCEPTION 'Registration override programme enrolment must belong to the selected student';
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER trg_registration_override_student_enrolment
    BEFORE INSERT OR UPDATE OF student_id, programme_enrolment_id ON registration_overrides
    FOR EACH ROW EXECUTE FUNCTION enforce_registration_override_student_enrolment();
