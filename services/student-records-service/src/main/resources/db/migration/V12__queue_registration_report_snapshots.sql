-- Author: Tinashe K
-- Rows from earlier releases have already been handed to the document outbox.
ALTER TABLE registration_report_requests ADD COLUMN snapshot_pending boolean NOT NULL DEFAULT false;
ALTER TABLE registration_report_requests_aud ADD COLUMN snapshot_pending boolean;
CREATE INDEX registration_report_pending_idx ON registration_report_requests (requested_at,id)
    WHERE snapshot_pending AND deleted_at IS NULL;
CREATE INDEX registration_report_history_idx ON registration_report_requests (requested_by_user_id,requested_at DESC,id)
    WHERE deleted_at IS NULL;
