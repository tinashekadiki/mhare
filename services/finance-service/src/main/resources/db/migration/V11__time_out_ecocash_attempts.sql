-- Author: Tinashe K
-- Timeout ends a local prompt. A later debit on any previous attempt still needs reconciliation.
ALTER TABLE ecocash_payment_attempts
  DROP CONSTRAINT ecocash_payment_attempts_state_check,
  ADD CONSTRAINT ecocash_payment_attempts_state_check
    CHECK (state IN ('PENDING','CONFIRMED','FAILED','RECONCILIATION_REQUIRED','PAID_ELSEWHERE','TIMEOUT'));
-- An earlier prompt may require review while a newer one is in progress.
CREATE UNIQUE INDEX uk_ecocash_pending_reference ON ecocash_payment_attempts(payment_reference_id)
 WHERE deleted_at IS NULL AND state='PENDING';
DROP INDEX uk_ecocash_unresolved_reference;
CREATE INDEX ix_ecocash_pending_deadline ON ecocash_payment_attempts(created_at)
 WHERE deleted_at IS NULL AND state='PENDING';
