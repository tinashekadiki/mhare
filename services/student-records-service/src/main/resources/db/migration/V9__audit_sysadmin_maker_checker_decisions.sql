-- Author: Tinashe K
-- Each key names a checker decision and its value is the authenticated Sysadmin UUID.

ALTER TABLE programme_transfer_decisions ADD COLUMN sysadmin_decisions jsonb NOT NULL DEFAULT '{}';
ALTER TABLE programme_transfer_decisions_aud ADD COLUMN sysadmin_decisions jsonb;

ALTER TABLE programme_transfer_requests ADD COLUMN sysadmin_decisions jsonb NOT NULL DEFAULT '{}';
ALTER TABLE programme_transfer_requests_aud ADD COLUMN sysadmin_decisions jsonb;

ALTER TABLE programme_transfer_requests
    DROP CONSTRAINT ck_programme_transfer_maker_checker,
    ADD CONSTRAINT ck_programme_transfer_maker_checker CHECK (
        decided_by_user_id IS NULL OR (decided_by_user_id <> requested_by_user_id OR COALESCE(sysadmin_decisions ->> 'decision' = decided_by_user_id::text, false))
    );

ALTER TABLE registration_amendments ADD COLUMN sysadmin_decisions jsonb NOT NULL DEFAULT '{}';
ALTER TABLE registration_amendments_aud ADD COLUMN sysadmin_decisions jsonb;

ALTER TABLE registration_amendments
    DROP CONSTRAINT ck_registration_amendment_maker_checker,
    ADD CONSTRAINT ck_registration_amendment_maker_checker CHECK (
        decided_by_user_id IS NULL OR (decided_by_user_id <> requested_by_user_id OR COALESCE(sysadmin_decisions ->> 'decision' = decided_by_user_id::text, false))
    );

ALTER TABLE registration_overrides ADD COLUMN sysadmin_decisions jsonb NOT NULL DEFAULT '{}';
ALTER TABLE registration_overrides_aud ADD COLUMN sysadmin_decisions jsonb;

ALTER TABLE registration_overrides
    DROP CONSTRAINT ck_registration_overrides_maker_checker,
    ADD CONSTRAINT ck_registration_overrides_maker_checker CHECK (
        decided_by_user_id IS NULL OR (decided_by_user_id <> requested_by_user_id OR COALESCE(sysadmin_decisions ->> 'decision' = decided_by_user_id::text, false))
    );

ALTER TABLE registration_windows ADD COLUMN sysadmin_decisions jsonb NOT NULL DEFAULT '{}';
ALTER TABLE registration_windows_aud ADD COLUMN sysadmin_decisions jsonb;

ALTER TABLE registration_windows
    DROP CONSTRAINT ck_registration_windows_maker_checker,
    ADD CONSTRAINT ck_registration_windows_maker_checker CHECK (
        approved_by_user_id IS NULL OR (approved_by_user_id <> requested_by_user_id OR COALESCE(sysadmin_decisions ->> 'approval' = approved_by_user_id::text, false))
    );

ALTER TABLE student_lifecycle_change_requests ADD COLUMN sysadmin_decisions jsonb NOT NULL DEFAULT '{}';
ALTER TABLE student_lifecycle_change_requests_aud ADD COLUMN sysadmin_decisions jsonb;

ALTER TABLE student_lifecycle_change_requests
    DROP CONSTRAINT ck_student_lifecycle_request_maker_checker,
    ADD CONSTRAINT ck_student_lifecycle_request_maker_checker CHECK (
        decided_by_user_id IS NULL OR (decided_by_user_id <> requested_by_user_id OR COALESCE(sysadmin_decisions ->> 'decision' = decided_by_user_id::text, false))
    );
