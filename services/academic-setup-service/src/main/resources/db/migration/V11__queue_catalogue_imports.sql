-- Author: Tinashe K
-- Transient technical queue. Catalogue entities and their Envers histories remain authoritative.
CREATE TABLE catalogue_import_jobs (
    id uuid PRIMARY KEY,
    dataset text NOT NULL,
    filename text NOT NULL,
    scope_id uuid,
    programme_id uuid,
    root_only boolean NOT NULL,
    skip_existing_codes boolean NOT NULL,
    mode text NOT NULL CHECK (mode IN ('PREVIEW','APPLY')),
    source_job_id uuid,
    applied_job_id uuid,
    contents bytea CHECK (octet_length(contents) <= 524288),
    digest text,
    state text NOT NULL DEFAULT 'QUEUED' CHECK (state IN ('QUEUED','RUNNING','SUCCEEDED','FAILED')),
    claim_id uuid,
    attempts integer NOT NULL DEFAULT 0,
    detail text,
    completed integer NOT NULL DEFAULT 0,
    total integer NOT NULL DEFAULT 0,
    row_count integer NOT NULL DEFAULT 0,
    error_count integer NOT NULL DEFAULT 0,
    skipped_count integer NOT NULL DEFAULT 0,
    sample_count integer NOT NULL DEFAULT 0,
    can_skip boolean NOT NULL DEFAULT false,
    expires_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    created_by_user_id uuid NOT NULL,
    modified_by_user_id uuid NOT NULL,
    deleted_at timestamptz,
    deleted_by_user_id uuid,
    version bigint NOT NULL DEFAULT 0,
    UNIQUE (source_job_id, mode)
);
CREATE INDEX catalogue_import_owner ON catalogue_import_jobs(created_by_user_id, created_at DESC, id);
CREATE INDEX catalogue_import_queue ON catalogue_import_jobs(created_at, id) WHERE state IN ('QUEUED','RUNNING');
CREATE INDEX catalogue_import_expiry ON catalogue_import_jobs(expires_at) WHERE expires_at IS NOT NULL;

CREATE TABLE catalogue_import_rows (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    job_id uuid NOT NULL REFERENCES catalogue_import_jobs(id) ON DELETE CASCADE,
    section text NOT NULL CHECK (section IN ('sample','errors','skipped')),
    entry jsonb NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    created_by_user_id uuid NOT NULL,
    modified_by_user_id uuid NOT NULL,
    deleted_at timestamptz,
    deleted_by_user_id uuid,
    version bigint NOT NULL DEFAULT 0
);
CREATE INDEX catalogue_import_row_page ON catalogue_import_rows(job_id,section,id);
