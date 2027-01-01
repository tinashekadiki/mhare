-- Author: Tinashe K
-- Temporary requester-scoped work queue and derived output cache, no business records.
create table report_runs (
    id uuid primary key,
    subject text not null,
    report_code text not null,
    title text not null,
    parameters text not null,
    state text not null check(state in ('QUEUED','RUNNING','SUCCEEDED','FAILED')),
    completed integer not null default 0,
    detail text,
    filename text,
    pdf bytea, csv bytea, xlsx bytea,
    expires_at timestamptz not null default now() + interval '30 minutes',
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    created_by_user_id uuid not null,
    modified_by_user_id uuid not null,
    deleted_at timestamptz,
    deleted_by_user_id uuid,
    version bigint not null default 0
);
create index report_runs_history on report_runs(subject,created_at desc,id);
create index report_runs_expiry on report_runs(expires_at);
create unique index report_runs_active on report_runs(subject,report_code,md5(parameters))
where state in ('QUEUED','RUNNING');
