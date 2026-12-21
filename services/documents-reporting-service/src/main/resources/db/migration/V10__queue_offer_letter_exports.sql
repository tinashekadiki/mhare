-- Author: Tinashe K
-- Short-lived work queue only. Permanent export evidence is recorded by OfferLetterExportAudit.
CREATE TABLE offer_letter_export_jobs (
    id uuid PRIMARY KEY,
    intake_id uuid NOT NULL,
    programme_id uuid NOT NULL,
    format varchar(12) NOT NULL CHECK (format IN ('ZIP', 'MERGED_PDF')),
    state varchar(10) NOT NULL DEFAULT 'QUEUED' CHECK (state IN ('QUEUED','RUNNING','SUCCEEDED','FAILED')),
    completed integer NOT NULL DEFAULT 0,
    total integer NOT NULL DEFAULT 0,
    checksum varchar(64),
    source_digest varchar(64),
    storage_version varchar(500),
    detail varchar(500),
    expires_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    created_by_user_id uuid NOT NULL,
    modified_by_user_id uuid NOT NULL,
    deleted_at timestamptz,
    deleted_by_user_id uuid,
    version bigint NOT NULL DEFAULT 0
);
CREATE INDEX offer_letter_jobs_history_idx ON offer_letter_export_jobs(created_by_user_id,created_at DESC,id);
CREATE INDEX offer_letter_jobs_claim_idx ON offer_letter_export_jobs(created_at,id) WHERE state='QUEUED';
CREATE INDEX offer_letter_jobs_expiry_idx ON offer_letter_export_jobs(expires_at) WHERE expires_at IS NOT NULL;
CREATE UNIQUE INDEX offer_letter_jobs_active_scope_idx ON offer_letter_export_jobs(created_by_user_id,intake_id,programme_id,format)
    WHERE state IN ('QUEUED','RUNNING') AND deleted_at IS NULL;
