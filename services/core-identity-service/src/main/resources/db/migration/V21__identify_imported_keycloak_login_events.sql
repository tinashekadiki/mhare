-- Author: Tinashe K
-- A login attempt has an event ID even when there is no user or session.
ALTER TABLE login_events ADD COLUMN keycloak_event_id varchar(128);
ALTER TABLE login_events_aud ADD COLUMN keycloak_event_id varchar(128);
CREATE UNIQUE INDEX uk_login_events_keycloak_event_id ON login_events (keycloak_event_id)
    WHERE keycloak_event_id IS NOT NULL;
CREATE INDEX ix_imported_login_events_occurred_at ON login_events (occurred_at DESC)
    WHERE keycloak_event_id IS NOT NULL;
