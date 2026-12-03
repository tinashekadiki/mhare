-- Author: Tinashe K
-- Each key names a checker decision and its value is the authenticated Sysadmin UUID.

ALTER TABLE curriculum_module_requirements ADD COLUMN sysadmin_decisions jsonb NOT NULL DEFAULT '{}';
ALTER TABLE curriculum_module_requirements_aud ADD COLUMN sysadmin_decisions jsonb;

ALTER TABLE module_offering_policies ADD COLUMN sysadmin_decisions jsonb NOT NULL DEFAULT '{}';
ALTER TABLE module_offering_policies_aud ADD COLUMN sysadmin_decisions jsonb;

ALTER TABLE programme_versions ADD COLUMN sysadmin_decisions jsonb NOT NULL DEFAULT '{}';
ALTER TABLE programme_versions_aud ADD COLUMN sysadmin_decisions jsonb;
