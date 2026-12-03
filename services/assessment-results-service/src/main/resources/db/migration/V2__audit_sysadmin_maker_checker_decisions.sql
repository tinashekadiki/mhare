-- Author: Tinashe K
-- Each key names a checker decision and its value is the authenticated Sysadmin UUID.

ALTER TABLE mark_amendment_requests ADD COLUMN sysadmin_decisions jsonb NOT NULL DEFAULT '{}';
ALTER TABLE mark_amendment_requests_aud ADD COLUMN sysadmin_decisions jsonb;

ALTER TABLE published_result_amendments ADD COLUMN sysadmin_decisions jsonb NOT NULL DEFAULT '{}';
ALTER TABLE published_result_amendments_aud ADD COLUMN sysadmin_decisions jsonb;

ALTER TABLE published_result_amendments
    DROP CONSTRAINT ck_published_result_amendment_separation,
    ADD CONSTRAINT ck_published_result_amendment_separation CHECK (
        (reviewed_by_user_id IS NULL OR reviewed_by_user_id <> requested_by_user_id)
        AND (approved_by_user_id IS NULL OR (approved_by_user_id <> requested_by_user_id OR COALESCE(sysadmin_decisions ->> 'approval' = approved_by_user_id::text, false))
        AND (approved_by_user_id <> reviewed_by_user_id OR COALESCE(sysadmin_decisions ->> 'approval' = approved_by_user_id::text, false)))
        AND (applied_by_user_id IS NULL OR applied_by_user_id <> approved_by_user_id)
        AND (rejected_by_user_id IS NULL OR (rejected_by_user_id <> requested_by_user_id OR COALESCE(sysadmin_decisions ->> 'rejection' = rejected_by_user_id::text, false)))
    );

ALTER TABLE result_batches ADD COLUMN sysadmin_decisions jsonb NOT NULL DEFAULT '{}';
ALTER TABLE result_batches_aud ADD COLUMN sysadmin_decisions jsonb;

ALTER TABLE result_batches
    DROP CONSTRAINT ck_result_batch_separation,
    ADD CONSTRAINT ck_result_batch_separation CHECK (
        moderated_by_user_id IS NULL OR moderated_by_user_id <> submitted_by_user_id
        AND (approved_by_user_id IS NULL OR (approved_by_user_id <> moderated_by_user_id OR COALESCE(sysadmin_decisions ->> 'approval' = approved_by_user_id::text, false)))
    );

ALTER TABLE student_overall_decisions ADD COLUMN sysadmin_decisions jsonb NOT NULL DEFAULT '{}';
ALTER TABLE student_overall_decisions_aud ADD COLUMN sysadmin_decisions jsonb;

ALTER TABLE student_overall_decisions
    DROP CONSTRAINT ck_student_overall_decision_separation,
    ADD CONSTRAINT ck_student_overall_decision_separation CHECK (
        (reviewed_by_user_id IS NULL OR reviewed_by_user_id <> calculated_by_user_id)
        AND (approved_by_user_id IS NULL OR (approved_by_user_id <> calculated_by_user_id OR COALESCE(sysadmin_decisions ->> 'approval' = approved_by_user_id::text, false))
        AND (approved_by_user_id <> reviewed_by_user_id OR COALESCE(sysadmin_decisions ->> 'approval' = approved_by_user_id::text, false)))
        AND (published_by_user_id IS NULL OR published_by_user_id <> calculated_by_user_id
        AND published_by_user_id <> reviewed_by_user_id
        AND published_by_user_id <> approved_by_user_id)
    );
