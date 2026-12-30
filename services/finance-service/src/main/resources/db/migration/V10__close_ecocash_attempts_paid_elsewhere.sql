-- Author: Tinashe K
-- PAID_ELSEWHERE closes the local request only. Late gateway evidence is still checked.
ALTER TABLE ecocash_payment_attempts
  DROP CONSTRAINT ecocash_payment_attempts_state_check,
  ADD CONSTRAINT ecocash_payment_attempts_state_check
    CHECK (state IN ('PENDING','CONFIRMED','FAILED','RECONCILIATION_REQUIRED','PAID_ELSEWHERE'));
