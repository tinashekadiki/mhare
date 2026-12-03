-- Author: Tinashe K
-- Each key names a checker decision and its value is the authenticated Sysadmin UUID.

ALTER TABLE notification_templates ADD COLUMN sysadmin_decisions jsonb NOT NULL DEFAULT '{}';
ALTER TABLE notification_templates_aud ADD COLUMN sysadmin_decisions jsonb;

ALTER TABLE notification_templates
    DROP CONSTRAINT ck_notification_template_approval,
    ADD CONSTRAINT ck_notification_template_approval CHECK (
        status::text = 'DRAFT'::text
        AND approved_by_user_id IS NULL
        AND approved_at IS NULL
        AND approval_reason IS NULL OR status::text <> 'DRAFT'::text
        AND approved_by_user_id IS NOT NULL
        AND approved_at IS NOT NULL
        AND length(TRIM(BOTH FROM approval_reason)) > 0
        AND (approved_by_user_id <> prepared_by_user_id OR COALESCE(sysadmin_decisions ->> 'approval' = approved_by_user_id::text, false))
    );
