-- Author: Tinashe K
-- Each key names a checker decision and its value is the authenticated Sysadmin UUID.

ALTER TABLE dining_plans ADD COLUMN sysadmin_decisions jsonb NOT NULL DEFAULT '{}';
ALTER TABLE dining_plans_aud ADD COLUMN sysadmin_decisions jsonb;

ALTER TABLE dining_plans
    DROP CONSTRAINT ck_dining_plan_approval,
    ADD CONSTRAINT ck_dining_plan_approval CHECK (
        status::text = 'DRAFT'::text
        AND approved_by_user_id IS NULL
        AND approved_at IS NULL
        AND approval_reason IS NULL OR status::text <> 'DRAFT'::text
        AND approved_by_user_id IS NOT NULL
        AND approved_at IS NOT NULL
        AND length(TRIM(BOTH FROM approval_reason)) > 0
        AND (approved_by_user_id <> prepared_by_user_id OR COALESCE(sysadmin_decisions ->> 'approval' = approved_by_user_id::text, false))
    );

ALTER TABLE meal_service_sessions ADD COLUMN sysadmin_decisions jsonb NOT NULL DEFAULT '{}';
ALTER TABLE meal_service_sessions_aud ADD COLUMN sysadmin_decisions jsonb;

ALTER TABLE meal_service_sessions
    DROP CONSTRAINT ck_meal_session_reconcile,
    ADD CONSTRAINT ck_meal_session_reconcile CHECK (
        status::text <> 'RECONCILED'::text
        AND reconciled_by_user_id IS NULL
        AND reconciled_at IS NULL
        AND reconciliation_reason IS NULL OR status::text = 'RECONCILED'::text
        AND reconciled_by_user_id IS NOT NULL
        AND reconciled_at IS NOT NULL
        AND length(TRIM(BOTH FROM reconciliation_reason)) > 0
        AND counted_servings IS NOT NULL
        AND (reconciled_by_user_id <> opened_by_user_id OR COALESCE(sysadmin_decisions ->> 'reconciliation' = reconciled_by_user_id::text, false))
    );

ALTER TABLE student_dietary_requirements ADD COLUMN sysadmin_decisions jsonb NOT NULL DEFAULT '{}';
ALTER TABLE student_dietary_requirements_aud ADD COLUMN sysadmin_decisions jsonb;

ALTER TABLE student_dietary_requirements
    DROP CONSTRAINT ck_dietary_requirement_resolution,
    ADD CONSTRAINT ck_dietary_requirement_resolution CHECK (
        status::text = 'ACTIVE'::text
        AND resolved_by_user_id IS NULL
        AND resolved_at IS NULL
        AND resolution_reason IS NULL OR status::text <> 'ACTIVE'::text
        AND resolved_by_user_id IS NOT NULL
        AND resolved_at IS NOT NULL
        AND length(TRIM(BOTH FROM resolution_reason)) > 0
        AND (resolved_by_user_id <> recorded_by_user_id OR COALESCE(sysadmin_decisions ->> 'resolution' = resolved_by_user_id::text, false))
    );

ALTER TABLE student_dining_assignments ADD COLUMN sysadmin_decisions jsonb NOT NULL DEFAULT '{}';
ALTER TABLE student_dining_assignments_aud ADD COLUMN sysadmin_decisions jsonb;

ALTER TABLE student_dining_assignments
    DROP CONSTRAINT ck_student_dining_assignment_approval,
    ADD CONSTRAINT ck_student_dining_assignment_approval CHECK (
        (status::text = ANY (ARRAY['DRAFT'::character varying::text, 'CANCELLED'::character varying::text]))
        AND approved_by_user_id IS NULL
        AND approved_at IS NULL
        AND approval_reason IS NULL OR (status::text = ANY (ARRAY['ACTIVE'::character varying::text, 'SUSPENDED'::character varying::text, 'ENDED'::character varying::text]))
        AND approved_by_user_id IS NOT NULL
        AND approved_at IS NOT NULL
        AND length(TRIM(BOTH FROM approval_reason)) > 0
        AND (approved_by_user_id <> prepared_by_user_id OR COALESCE(sysadmin_decisions ->> 'approval' = approved_by_user_id::text, false))
    );
