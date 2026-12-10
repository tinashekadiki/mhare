-- Author: Tinashe K
ALTER TABLE uploaded_documents DROP CONSTRAINT ck_uploaded_documents_owner_type;
ALTER TABLE uploaded_documents ADD CONSTRAINT ck_uploaded_documents_owner_type CHECK (
    owner_type IN ('APPLICANT','APPLICATION','STUDENT','STAFF','FINANCE_RECORD','ACADEMIC_WORKFLOW','INSTITUTION','REFEREE_INVITATION'));
CREATE UNIQUE INDEX uk_referee_invitation_letter_content
    ON uploaded_documents(owner_id, checksum_sha256) WHERE owner_type='REFEREE_INVITATION' AND deleted_at IS NULL;
