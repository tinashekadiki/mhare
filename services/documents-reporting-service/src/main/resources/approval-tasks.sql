-- Author: Tinashe K
select case when 'DOCUMENTS_APPLICATION_EVIDENCE_VERIFY' in (:permissions)
            then 'DOCUMENTS_APPLICATION_EVIDENCE_VERIFY' else 'ADMISSIONS_APPLICATION_REVIEW' end, t.id, 'Verify application evidence', t.document_type_code,
       '/operations/register-records/uploaded-documents/' || t.id, t.updated_at, array[t.uploaded_by_user_id]
from uploaded_documents t
where t.deleted_at is null and t.verification_status = 'PENDING' and t.owner_type='APPLICATION'
