-- Author: Tinashe K
-- Each key names a checker decision and its value is the authenticated Sysadmin UUID.

ALTER TABLE admission_requirement_sets ADD COLUMN sysadmin_decisions jsonb NOT NULL DEFAULT '{}';
ALTER TABLE admission_requirement_sets_aud ADD COLUMN sysadmin_decisions jsonb;
