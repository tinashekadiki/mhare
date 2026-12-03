-- Author: Tinashe K
-- Each key names a checker decision and its value is the authenticated Sysadmin UUID.

ALTER TABLE uploaded_documents ADD COLUMN sysadmin_decisions jsonb NOT NULL DEFAULT '{}';
ALTER TABLE uploaded_documents_aud ADD COLUMN sysadmin_decisions jsonb;
