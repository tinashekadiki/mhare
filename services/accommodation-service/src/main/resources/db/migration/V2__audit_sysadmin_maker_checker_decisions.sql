-- Author: Tinashe K
-- Each key names a checker decision and its value is the authenticated Sysadmin UUID.

ALTER TABLE accommodation_application_periods ADD COLUMN sysadmin_decisions jsonb NOT NULL DEFAULT '{}';
ALTER TABLE accommodation_application_periods_aud ADD COLUMN sysadmin_decisions jsonb;

ALTER TABLE accommodation_application_periods
    DROP CONSTRAINT ck_accommodation_period_approval,
    ADD CONSTRAINT ck_accommodation_period_approval CHECK (
        status::text = 'DRAFT'::text
        AND approved_by_user_id IS NULL
        AND approved_at IS NULL
        AND approval_reason IS NULL OR status::text <> 'DRAFT'::text
        AND approved_by_user_id IS NOT NULL
        AND approved_at IS NOT NULL
        AND length(TRIM(BOTH FROM approval_reason)) > 0
        AND (approved_by_user_id <> prepared_by_user_id OR COALESCE(sysadmin_decisions ->> 'approval' = approved_by_user_id::text, false))
    );

ALTER TABLE accommodation_rates ADD COLUMN sysadmin_decisions jsonb NOT NULL DEFAULT '{}';
ALTER TABLE accommodation_rates_aud ADD COLUMN sysadmin_decisions jsonb;

ALTER TABLE accommodation_rates
    DROP CONSTRAINT ck_accommodation_rate_approval,
    ADD CONSTRAINT ck_accommodation_rate_approval CHECK (
        status::text = 'DRAFT'::text
        AND approved_by_user_id IS NULL
        AND approved_at IS NULL
        AND approval_reason IS NULL OR (status::text = ANY (ARRAY['ACTIVE'::character varying::text, 'RETIRED'::character varying::text]))
        AND approved_by_user_id IS NOT NULL
        AND approved_at IS NOT NULL
        AND length(TRIM(BOTH FROM approval_reason)) > 0
        AND (approved_by_user_id <> prepared_by_user_id OR COALESCE(sysadmin_decisions ->> 'approval' = approved_by_user_id::text, false))
    );

ALTER TABLE room_allocations ADD COLUMN sysadmin_decisions jsonb NOT NULL DEFAULT '{}';
ALTER TABLE room_allocations_aud ADD COLUMN sysadmin_decisions jsonb;

ALTER TABLE room_allocations
    DROP CONSTRAINT ck_room_allocation_approval,
    ADD CONSTRAINT ck_room_allocation_approval CHECK (
        status::text = 'PROPOSED'::text
        AND approved_by_user_id IS NULL
        AND approved_at IS NULL
        AND approval_reason IS NULL OR status::text = 'CANCELLED'::text
        AND approved_by_user_id IS NULL
        AND approved_at IS NULL
        AND approval_reason IS NULL OR status::text <> 'PROPOSED'::text
        AND approved_by_user_id IS NOT NULL
        AND approved_at IS NOT NULL
        AND length(TRIM(BOTH FROM approval_reason)) > 0
        AND (approved_by_user_id <> allocated_by_user_id OR COALESCE(sysadmin_decisions ->> 'approval' = approved_by_user_id::text, false))
    );
