-- Author: Tinashe K
-- Ephemeral technical job state and derived cells. No authoritative business records.
CREATE TABLE admissions_report_jobs (
    id uuid PRIMARY KEY,
    owner_subject text NOT NULL,
    report_code varchar(50) NOT NULL,
    format varchar(10),
    state varchar(15) NOT NULL CHECK (state IN ('QUEUED','RUNNING','SUCCEEDED','FAILED')),
    metadata jsonb,
    filename text,
    content_type text,
    payload bytea,
    failure text,
    expires_at timestamptz NOT NULL DEFAULT now() + interval '30 minutes',
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    created_by_user_id uuid,
    modified_by_user_id uuid,
    deleted_at timestamptz,
    deleted_by_user_id uuid,
    version bigint NOT NULL DEFAULT 0
);
CREATE INDEX admissions_report_expiry ON admissions_report_jobs(expires_at);
CREATE INDEX admissions_report_owner ON admissions_report_jobs(owner_subject,state);

CREATE TABLE admissions_report_cells (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    job_id uuid NOT NULL REFERENCES admissions_report_jobs(id) ON DELETE CASCADE,
    cells text[] NOT NULL,
    partial boolean NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    created_by_user_id uuid,
    modified_by_user_id uuid,
    deleted_at timestamptz,
    deleted_by_user_id uuid,
    version bigint NOT NULL DEFAULT 0
);
CREATE INDEX admissions_report_page ON admissions_report_cells(job_id,partial,id);
