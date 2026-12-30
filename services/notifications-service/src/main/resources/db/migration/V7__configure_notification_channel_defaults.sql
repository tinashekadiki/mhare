-- Author: Tinashe K
CREATE TABLE notification_channel_defaults (
    id uuid PRIMARY KEY,
    channel varchar(12) NOT NULL CHECK (channel IN ('EMAIL','SMS')),
    mode varchar(16) NOT NULL CHECK (mode IN ('DEFAULT','DISABLED','CUSTOM')),
    endpoint varchar(500), port integer, security varchar(16),
    sender varchar(254), display_name varchar(120), username varchar(254),
    protected_credential text,
    created_at timestamptz NOT NULL, updated_at timestamptz NOT NULL,
    created_by_user_id uuid, modified_by_user_id uuid, deleted_at timestamptz, deleted_by_user_id uuid,
    version bigint NOT NULL DEFAULT 0
);
CREATE UNIQUE INDEX active_notification_channel ON notification_channel_defaults(channel) WHERE deleted_at IS NULL;

-- Never retain passwords, tokens or their ciphertext in revision history.
CREATE TABLE notification_channel_defaults_aud (
    id uuid NOT NULL, rev integer NOT NULL REFERENCES revinfo(rev), revtype smallint,
    channel varchar(12), mode varchar(16), endpoint varchar(500), port integer, security varchar(16),
    sender varchar(254), display_name varchar(120), username varchar(254),
    created_at timestamptz, updated_at timestamptz, created_by_user_id uuid, modified_by_user_id uuid,
    deleted_at timestamptz, deleted_by_user_id uuid, version bigint,
    PRIMARY KEY(id,rev)
);
