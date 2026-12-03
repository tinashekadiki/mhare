-- Author: Tinashe K
-- Each key names a checker decision and its value is the authenticated Sysadmin UUID.

ALTER TABLE exchange_rates ADD COLUMN sysadmin_decisions jsonb NOT NULL DEFAULT '{}';
ALTER TABLE exchange_rates_aud ADD COLUMN sysadmin_decisions jsonb;

ALTER TABLE exchange_rates
    DROP CONSTRAINT ck_exchange_rate_actor_separation,
    ADD CONSTRAINT ck_exchange_rate_actor_separation CHECK (
        approved_by_user_id IS NULL OR (approved_by_user_id <> prepared_by_user_id OR COALESCE(sysadmin_decisions ->> 'approval' = approved_by_user_id::text, false))
    );

ALTER TABLE finance_billing_events ADD COLUMN sysadmin_decisions jsonb NOT NULL DEFAULT '{}';
ALTER TABLE finance_billing_events_aud ADD COLUMN sysadmin_decisions jsonb;

ALTER TABLE finance_billing_events
    DROP CONSTRAINT ck_finance_billing_event_actor_separation,
    ADD CONSTRAINT ck_finance_billing_event_actor_separation CHECK (
        (approved_by_user_id IS NULL OR (approved_by_user_id <> prepared_by_user_id OR COALESCE(sysadmin_decisions ->> 'approval' = approved_by_user_id::text, false)))
        AND (rejected_by_user_id IS NULL OR (rejected_by_user_id <> prepared_by_user_id OR COALESCE(sysadmin_decisions ->> 'rejection' = rejected_by_user_id::text, false)))
    );

ALTER TABLE finance_billing_policies ADD COLUMN sysadmin_decisions jsonb NOT NULL DEFAULT '{}';
ALTER TABLE finance_billing_policies_aud ADD COLUMN sysadmin_decisions jsonb;

ALTER TABLE finance_billing_policies
    DROP CONSTRAINT ck_finance_billing_policy_actor_separation,
    ADD CONSTRAINT ck_finance_billing_policy_actor_separation CHECK (
        activated_by_user_id IS NULL OR (activated_by_user_id <> prepared_by_user_id OR COALESCE(sysadmin_decisions ->> 'approval' = activated_by_user_id::text, false))
    );

ALTER TABLE finance_credit_notes ADD COLUMN sysadmin_decisions jsonb NOT NULL DEFAULT '{}';
ALTER TABLE finance_credit_notes_aud ADD COLUMN sysadmin_decisions jsonb;

ALTER TABLE finance_credit_notes
    DROP CONSTRAINT ck_finance_credit_note_status,
    ADD CONSTRAINT ck_finance_credit_note_status CHECK (
        status::text = 'DRAFT'::text
        AND posted_by_user_id IS NULL
        AND posted_at IS NULL
        AND posting_reason IS NULL OR status::text = 'POSTED'::text
        AND posted_by_user_id IS NOT NULL
        AND posted_at IS NOT NULL
        AND length(TRIM(BOTH FROM posting_reason)) > 0
        AND (posted_by_user_id <> prepared_by_user_id OR COALESCE(sysadmin_decisions ->> 'approval' = posted_by_user_id::text, false))
    );

ALTER TABLE finance_fee_catalogues ADD COLUMN sysadmin_decisions jsonb NOT NULL DEFAULT '{}';
ALTER TABLE finance_fee_catalogues_aud ADD COLUMN sysadmin_decisions jsonb;

ALTER TABLE finance_fee_catalogues
    DROP CONSTRAINT ck_finance_fee_catalogue_actor_separation,
    ADD CONSTRAINT ck_finance_fee_catalogue_actor_separation CHECK (
        activated_by_user_id IS NULL OR (activated_by_user_id <> prepared_by_user_id OR COALESCE(sysadmin_decisions ->> 'approval' = activated_by_user_id::text, false))
    );

ALTER TABLE finance_fee_rules ADD COLUMN sysadmin_decisions jsonb NOT NULL DEFAULT '{}';
ALTER TABLE finance_fee_rules_aud ADD COLUMN sysadmin_decisions jsonb;

ALTER TABLE finance_fee_rules
    DROP CONSTRAINT ck_finance_fee_rule_actor_separation,
    ADD CONSTRAINT ck_finance_fee_rule_actor_separation CHECK (
        approved_by_user_id IS NULL OR (approved_by_user_id <> prepared_by_user_id OR COALESCE(sysadmin_decisions ->> 'approval' = approved_by_user_id::text, false))
    );

ALTER TABLE finance_fee_structures ADD COLUMN sysadmin_decisions jsonb NOT NULL DEFAULT '{}';
ALTER TABLE finance_fee_structures_aud ADD COLUMN sysadmin_decisions jsonb;

ALTER TABLE finance_fee_structures
    DROP CONSTRAINT ck_finance_fee_structure_actor_separation,
    ADD CONSTRAINT ck_finance_fee_structure_actor_separation CHECK (
        activated_by_user_id IS NULL OR (activated_by_user_id <> prepared_by_user_id OR COALESCE(sysadmin_decisions ->> 'approval' = activated_by_user_id::text, false))
    );

ALTER TABLE finance_student_discount_rules ADD COLUMN sysadmin_decisions jsonb NOT NULL DEFAULT '{}';
ALTER TABLE finance_student_discount_rules_aud ADD COLUMN sysadmin_decisions jsonb;

ALTER TABLE finance_student_discount_rules
    DROP CONSTRAINT ck_finance_student_discount_actor_separation,
    ADD CONSTRAINT ck_finance_student_discount_actor_separation CHECK (
        activated_by_user_id IS NULL OR (activated_by_user_id <> prepared_by_user_id OR COALESCE(sysadmin_decisions ->> 'approval' = activated_by_user_id::text, false))
    );

ALTER TABLE student_account_payments ADD COLUMN sysadmin_decisions jsonb NOT NULL DEFAULT '{}';
ALTER TABLE student_account_payments_aud ADD COLUMN sysadmin_decisions jsonb;

ALTER TABLE student_account_payments
    DROP CONSTRAINT ck_student_account_payment_actor_separation,
    ADD CONSTRAINT ck_student_account_payment_actor_separation CHECK (
        (reconciled_by_user_id IS NULL OR (reconciled_by_user_id <> captured_by_user_id OR COALESCE(sysadmin_decisions ->> 'approval' = reconciled_by_user_id::text, false)))
        AND (rejected_by_user_id IS NULL OR (rejected_by_user_id <> captured_by_user_id OR COALESCE(sysadmin_decisions ->> 'rejection' = rejected_by_user_id::text, false)))
    );

ALTER TABLE student_financial_clearance_policies ADD COLUMN sysadmin_decisions jsonb NOT NULL DEFAULT '{}';
ALTER TABLE student_financial_clearance_policies_aud ADD COLUMN sysadmin_decisions jsonb;

ALTER TABLE student_financial_clearance_policies
    DROP CONSTRAINT ck_financial_clearance_policy_maker_checker,
    ADD CONSTRAINT ck_financial_clearance_policy_maker_checker CHECK (
        approved_by_user_id IS NULL OR (approved_by_user_id <> requested_by_user_id OR COALESCE(sysadmin_decisions ->> 'approval' = approved_by_user_id::text, false))
    );
