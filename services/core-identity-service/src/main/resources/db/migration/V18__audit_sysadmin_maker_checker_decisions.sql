-- Author: Tinashe K
-- Each key names a checker decision and its value is the authenticated Sysadmin UUID.

ALTER TABLE authorization_approval_requests ADD COLUMN sysadmin_decisions jsonb NOT NULL DEFAULT '{}';
ALTER TABLE authorization_approval_requests_aud ADD COLUMN sysadmin_decisions jsonb;

ALTER TABLE authorization_assignments ADD COLUMN sysadmin_decisions jsonb NOT NULL DEFAULT '{}';
ALTER TABLE authorization_assignments_aud ADD COLUMN sysadmin_decisions jsonb;

ALTER TABLE authorization_role_versions ADD COLUMN sysadmin_decisions jsonb NOT NULL DEFAULT '{}';
ALTER TABLE authorization_role_versions_aud ADD COLUMN sysadmin_decisions jsonb;
