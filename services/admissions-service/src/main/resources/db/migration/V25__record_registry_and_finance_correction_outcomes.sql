-- Author: Tinashe K
ALTER TABLE admission_decision_corrections
 ADD COLUMN confirmed_offer_id uuid,
 ADD COLUMN confirmed_student_id uuid,
 ADD COLUMN registry_action varchar(40),
 ADD COLUMN registry_record_id uuid,
 ADD COLUMN registry_reason varchar(1000),
 ADD COLUMN registry_actor uuid,
 ADD COLUMN registry_at timestamptz,
 ADD COLUMN finance_action varchar(40),
 ADD COLUMN finance_record_id uuid,
 ADD COLUMN finance_reason varchar(1000),
 ADD COLUMN finance_actor uuid,
 ADD COLUMN finance_at timestamptz;
ALTER TABLE admission_decision_corrections_aud
 ADD COLUMN confirmed_offer_id uuid,
 ADD COLUMN confirmed_student_id uuid,
 ADD COLUMN registry_action varchar(40),
 ADD COLUMN registry_record_id uuid,
 ADD COLUMN registry_reason varchar(1000),
 ADD COLUMN registry_actor uuid,
 ADD COLUMN registry_at timestamptz,
 ADD COLUMN finance_action varchar(40),
 ADD COLUMN finance_record_id uuid,
 ADD COLUMN finance_reason varchar(1000),
 ADD COLUMN finance_actor uuid,
 ADD COLUMN finance_at timestamptz;

ALTER TABLE admission_decision_corrections DROP CONSTRAINT admission_decision_corrections_state_check;
ALTER TABLE admission_decision_corrections ADD CONSTRAINT ck_correction_progress CHECK(state IN ('PENDING','REJECTED','APPLIED','AWAITING_REGISTRY','AWAITING_FINANCE','RECONCILED'));
ALTER TABLE admission_decision_corrections ADD CONSTRAINT ck_correction_registry_evidence CHECK(
 (state IN ('AWAITING_FINANCE','RECONCILED')) = (num_nonnulls(confirmed_offer_id,confirmed_student_id,registry_reason,registry_actor,registry_action,registry_at)=6));
ALTER TABLE admission_decision_corrections ADD CONSTRAINT ck_correction_finance_evidence CHECK(
 (state='RECONCILED') = (num_nonnulls(finance_action,finance_reason,finance_actor,finance_at)=4));
DROP INDEX uk_admission_decision_correction_pending;
CREATE UNIQUE INDEX uk_admission_decision_correction_pending ON admission_decision_corrections(application_id)
 WHERE deleted_at IS NULL AND state IN ('PENDING','AWAITING_REGISTRY','AWAITING_FINANCE');
