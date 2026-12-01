-- Author: Tinashe K
-- Preserve historical approval evidence; never bulk-approve existing registrations.
ALTER TABLE registration_sessions
    ADD COLUMN automatically_confirmed boolean NOT NULL DEFAULT false;

ALTER TABLE registration_sessions_aud
    ADD COLUMN automatically_confirmed boolean;

ALTER TABLE registration_sessions
    DROP CONSTRAINT ck_registration_sessions_timestamps;

ALTER TABLE registration_sessions
    ADD CONSTRAINT ck_registration_sessions_automatic_confirmation
        CHECK (NOT automatically_confirmed OR status = 'CONFIRMED'),
    ADD CONSTRAINT ck_registration_sessions_timestamps CHECK (
        (status = 'DRAFT' AND submitted_at IS NULL AND academic_approved_at IS NULL
            AND confirmed_at IS NULL AND rejected_at IS NULL)
        OR (status = 'SUBMITTED' AND submitted_at IS NOT NULL AND academic_approved_at IS NULL
            AND confirmed_at IS NULL AND rejected_at IS NULL)
        OR (status = 'ACADEMIC_APPROVED' AND submitted_at IS NOT NULL AND academic_approved_at IS NOT NULL
            AND confirmed_at IS NULL AND rejected_at IS NULL)
        OR (status = 'CONFIRMED' AND submitted_at IS NOT NULL
            AND (automatically_confirmed OR academic_approved_at IS NOT NULL)
            AND confirmed_at IS NOT NULL AND rejected_at IS NULL)
        OR (status = 'REJECTED' AND submitted_at IS NOT NULL AND confirmed_at IS NULL AND rejected_at IS NOT NULL)
        OR (status = 'CANCELLED' AND confirmed_at IS NULL)
    );

COMMENT ON COLUMN registration_sessions.automatically_confirmed IS
    'Completion validated automatically; confirmed_by_user_id identifies the completing user, not an academic approver.';
