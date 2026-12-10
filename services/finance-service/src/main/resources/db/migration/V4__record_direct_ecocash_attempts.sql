-- Author: Tinashe K
CREATE TABLE ecocash_payment_attempts (
  id uuid PRIMARY KEY, payment_reference_id uuid NOT NULL REFERENCES application_payment_references(id),
  request_id uuid NOT NULL, correlator varchar(64) NOT NULL UNIQUE, reference_code varchar(80) NOT NULL,
  amount numeric(12,2) NOT NULL CHECK (amount > 0), currency varchar(3) NOT NULL, subscriber varchar(9) NOT NULL,
  state varchar(32) NOT NULL CHECK (state IN ('PENDING','CONFIRMED','FAILED','RECONCILIATION_REQUIRED')),
  provider_reference varchar(120), created_at timestamptz NOT NULL, updated_at timestamptz NOT NULL,
  created_by_user_id uuid, modified_by_user_id uuid, deleted_at timestamptz, deleted_by_user_id uuid,
  version bigint NOT NULL DEFAULT 0, UNIQUE(payment_reference_id, request_id)
);
CREATE UNIQUE INDEX uk_ecocash_unresolved_reference ON ecocash_payment_attempts(payment_reference_id)
 WHERE deleted_at IS NULL AND state IN ('PENDING','RECONCILIATION_REQUIRED');
CREATE INDEX ix_ecocash_payment_history ON ecocash_payment_attempts(payment_reference_id,created_at DESC);
CREATE TABLE ecocash_payment_attempts_aud (
  id uuid NOT NULL, rev integer NOT NULL REFERENCES revinfo(rev), revtype smallint, payment_reference_id uuid,
  request_id uuid, correlator varchar(64), reference_code varchar(80), amount numeric(12,2), currency varchar(3),
  subscriber varchar(9), state varchar(32), provider_reference varchar(120), created_at timestamptz,
  updated_at timestamptz, created_by_user_id uuid, modified_by_user_id uuid, deleted_at timestamptz, deleted_by_user_id uuid,
  PRIMARY KEY(id,rev)
);
