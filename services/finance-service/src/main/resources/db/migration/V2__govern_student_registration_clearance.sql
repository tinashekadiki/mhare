-- Author: Tinashe K
-- Finance-owned, effective-dated registration-clearance policy and durable evaluations.

CREATE TABLE student_financial_clearance_policies (
    id uuid PRIMARY KEY,
    code varchar(50) NOT NULL UNIQUE,
    name varchar(180) NOT NULL,
    academic_period_id uuid,
    maximum_outstanding_base_amount numeric(19,2) NOT NULL,
    valid_from timestamptz NOT NULL,
    valid_until timestamptz,
    status varchar(20) NOT NULL,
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
    CONSTRAINT ck_financial_clearance_policy_amount
      CHECK (maximum_outstanding_base_amount >= 0),
    CONSTRAINT ck_financial_clearance_policy_dates
      CHECK (valid_until IS NULL OR valid_until > valid_from),
    CONSTRAINT ck_financial_clearance_policy_status
      CHECK (status IN ('DRAFT', 'ACTIVE', 'RETIRED')),
    CONSTRAINT ck_financial_clearance_policy_maker_checker
      CHECK (approved_by_user_id IS NULL OR approved_by_user_id <> requested_by_user_id),
    CONSTRAINT ck_financial_clearance_policy_lifecycle CHECK (
      (status = 'DRAFT' AND approved_by_user_id IS NULL AND approved_at IS NULL
        AND approval_reason IS NULL AND retired_by_user_id IS NULL AND retired_at IS NULL)
      OR (status = 'ACTIVE' AND approved_by_user_id IS NOT NULL AND approved_at IS NOT NULL
        AND length(trim(approval_reason)) > 0 AND retired_by_user_id IS NULL AND retired_at IS NULL)
      OR (status = 'RETIRED' AND approved_by_user_id IS NOT NULL AND approved_at IS NOT NULL
        AND retired_by_user_id IS NOT NULL AND retired_at IS NOT NULL
        AND length(trim(retirement_reason)) > 0)
    )
);

CREATE UNIQUE INDEX uk_financial_clearance_policy_active_global
    ON student_financial_clearance_policies ((1))
    WHERE deleted_at IS NULL AND status = 'ACTIVE' AND academic_period_id IS NULL;

CREATE UNIQUE INDEX uk_financial_clearance_policy_active_period
    ON student_financial_clearance_policies (academic_period_id)
    WHERE deleted_at IS NULL AND status = 'ACTIVE' AND academic_period_id IS NOT NULL;

CREATE TABLE student_financial_clearance_policies_aud (
    id uuid NOT NULL, rev integer NOT NULL REFERENCES revinfo(rev), revtype smallint,
    code varchar(50), name varchar(180), academic_period_id uuid,
    maximum_outstanding_base_amount numeric(19,2), valid_from timestamptz,
    valid_until timestamptz, status varchar(20), requested_by_user_id uuid,
    requested_at timestamptz, approved_by_user_id uuid, approved_at timestamptz,
    approval_reason varchar(1000), retired_by_user_id uuid, retired_at timestamptz,
    retirement_reason varchar(1000), created_at timestamptz, updated_at timestamptz,
    created_by_user_id uuid, modified_by_user_id uuid, deleted_at timestamptz,
    deleted_by_user_id uuid, version bigint,
    PRIMARY KEY (id, rev)
);

CREATE TABLE student_financial_clearance_evaluations (
    id uuid PRIMARY KEY,
    request_event_id uuid NOT NULL UNIQUE,
    registration_session_id uuid NOT NULL,
    student_id uuid NOT NULL,
    programme_enrolment_id uuid NOT NULL,
    academic_period_id uuid NOT NULL,
    student_finance_account_id uuid NOT NULL REFERENCES student_finance_accounts(id),
    policy_id uuid REFERENCES student_financial_clearance_policies(id),
    base_currency_code varchar(3) NOT NULL DEFAULT 'USD',
    outstanding_base_amount numeric(19,2) NOT NULL,
    cleared boolean NOT NULL,
    clearance_code varchar(80) NOT NULL,
    reason varchar(1000) NOT NULL,
    evaluated_at timestamptz NOT NULL,
    created_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL,
    created_by_user_id uuid,
    modified_by_user_id uuid,
    deleted_at timestamptz,
    deleted_by_user_id uuid,
    version bigint NOT NULL DEFAULT 0,
    CONSTRAINT ck_financial_clearance_evaluation_currency CHECK (base_currency_code = 'USD'),
    CONSTRAINT ck_financial_clearance_evaluation_code CHECK (length(trim(clearance_code)) > 0),
    CONSTRAINT ck_financial_clearance_evaluation_reason CHECK (length(trim(reason)) > 0)
);

CREATE INDEX idx_financial_clearance_evaluation_student
    ON student_financial_clearance_evaluations (student_id, academic_period_id, evaluated_at DESC)
    WHERE deleted_at IS NULL;

CREATE TABLE student_financial_clearance_evaluations_aud (
    id uuid NOT NULL, rev integer NOT NULL REFERENCES revinfo(rev), revtype smallint,
    request_event_id uuid, registration_session_id uuid, student_id uuid,
    programme_enrolment_id uuid, academic_period_id uuid, student_finance_account_id uuid,
    policy_id uuid, base_currency_code varchar(3), outstanding_base_amount numeric(19,2),
    cleared boolean, clearance_code varchar(80), reason varchar(1000), evaluated_at timestamptz,
    created_at timestamptz, updated_at timestamptz, created_by_user_id uuid,
    modified_by_user_id uuid, deleted_at timestamptz, deleted_by_user_id uuid, version bigint,
    PRIMARY KEY (id, rev)
);

CREATE OR REPLACE FUNCTION enforce_financial_clearance_policy_lifecycle()
RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
  IF TG_OP = 'DELETE' THEN
    RAISE EXCEPTION 'Financial-clearance policy evidence cannot be deleted; retire it';
  END IF;
  IF OLD.status = 'RETIRED' THEN
    RAISE EXCEPTION 'Retired financial-clearance policy evidence is immutable';
  END IF;
  IF OLD.status = 'ACTIVE' AND NEW.status <> 'RETIRED' THEN
    RAISE EXCEPTION 'An active financial-clearance policy can only be retired';
  END IF;
  IF OLD.status = 'DRAFT' AND NEW.status NOT IN ('DRAFT', 'ACTIVE') THEN
    RAISE EXCEPTION 'A draft financial-clearance policy can only be activated';
  END IF;
  IF OLD.status IN ('ACTIVE', 'RETIRED')
    AND ROW(NEW.code, NEW.name, NEW.academic_period_id,
            NEW.maximum_outstanding_base_amount, NEW.valid_from, NEW.valid_until,
            NEW.requested_by_user_id, NEW.requested_at)
      IS DISTINCT FROM
        ROW(OLD.code, OLD.name, OLD.academic_period_id,
            OLD.maximum_outstanding_base_amount, OLD.valid_from, OLD.valid_until,
            OLD.requested_by_user_id, OLD.requested_at) THEN
    RAISE EXCEPTION 'Activated financial-clearance policy definition is immutable';
  END IF;
  RETURN NEW;
END $$;

CREATE TRIGGER trg_financial_clearance_policy_lifecycle
BEFORE UPDATE OR DELETE ON student_financial_clearance_policies
FOR EACH ROW EXECUTE FUNCTION enforce_financial_clearance_policy_lifecycle();

CREATE OR REPLACE FUNCTION prevent_financial_clearance_evaluation_mutation()
RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
  RAISE EXCEPTION 'Financial-clearance evaluation evidence is immutable';
END $$;

CREATE TRIGGER trg_financial_clearance_evaluation_immutable
BEFORE UPDATE OR DELETE ON student_financial_clearance_evaluations
FOR EACH ROW EXECUTE FUNCTION prevent_financial_clearance_evaluation_mutation();
