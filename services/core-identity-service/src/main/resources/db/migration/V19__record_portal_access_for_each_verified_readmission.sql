-- Author: Tinashe K
ALTER TABLE student_portal_access_provisioning DROP CONSTRAINT uk_student_portal_access_student;
CREATE INDEX ix_student_portal_access_history ON student_portal_access_provisioning(student_id, provisioned_at);
