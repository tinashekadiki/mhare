-- Author: Tinashe K
-- ADR-0023 1.2: each assignable permission carries the controller groups (@PermissionGroup) that
-- use it, so "Roles and access" can offer service -> group -> permission selection. A permission
-- shared by several controllers lists each of their groups. Groups arrive with the next manifest
-- collection; until then a capability has no groups and is listed under its service only.
ALTER TABLE authorization_capabilities
    ADD COLUMN permission_groups jsonb NOT NULL DEFAULT '[]'::jsonb;

ALTER TABLE authorization_capabilities
    ADD CONSTRAINT ck_authorization_capabilities_groups_array
        CHECK (jsonb_typeof(permission_groups) = 'array');

ALTER TABLE authorization_capabilities_aud
    ADD COLUMN permission_groups jsonb;
