-- Author: Tinashe K
ALTER TABLE generated_documents ADD COLUMN source_finance_receipt_id uuid, ADD COLUMN application_fee_receipt_snapshot jsonb;
ALTER TABLE generated_documents_aud ADD COLUMN source_finance_receipt_id uuid, ADD COLUMN application_fee_receipt_snapshot jsonb;
CREATE UNIQUE INDEX uk_document_finance_receipt ON generated_documents(source_finance_receipt_id) WHERE source_finance_receipt_id IS NOT NULL;
ALTER TABLE generated_documents DROP CONSTRAINT ck_generated_document_type;
ALTER TABLE generated_documents ADD CONSTRAINT ck_generated_document_type CHECK (document_type IN ('RESULT_SLIP','OFFER_LETTER','STUDENT_ID_CARD','REGISTRATION_REPORT','APPLICATION_FEE_RECEIPT'));
ALTER TABLE generated_documents ADD CONSTRAINT ck_document_receipt_snapshot CHECK (
 (document_type='APPLICATION_FEE_RECEIPT' AND source_finance_receipt_id IS NOT NULL AND application_fee_receipt_snapshot IS NOT NULL AND jsonb_typeof(application_fee_receipt_snapshot)='object')
 OR (document_type<>'APPLICATION_FEE_RECEIPT' AND source_finance_receipt_id IS NULL AND application_fee_receipt_snapshot IS NULL)
);
ALTER TABLE generated_documents DROP CONSTRAINT ck_generated_document_source_kind;
ALTER TABLE generated_documents
  ADD CONSTRAINT ck_generated_document_source_kind CHECK (
    (document_type = 'RESULT_SLIP'
      AND progression_decision_projection_id IS NOT NULL
      AND source_progression_decision_id IS NOT NULL
      AND offer_letter_projection_id IS NULL
      AND source_student_identity_card_id IS NULL
      AND source_registration_report_request_id IS NULL)
    OR
    (document_type = 'OFFER_LETTER'
      AND offer_letter_projection_id IS NOT NULL
      AND progression_decision_projection_id IS NULL
      AND source_progression_decision_id IS NULL
      AND source_student_identity_card_id IS NULL
      AND source_registration_report_request_id IS NULL)
    OR
    (document_type = 'STUDENT_ID_CARD'
      AND source_student_identity_card_id IS NOT NULL
      AND owner_user_id IS NOT NULL
      AND student_id IS NOT NULL
      AND cardholder_name IS NOT NULL
      AND academic_unit_code IS NOT NULL
      AND academic_unit_name IS NOT NULL
      AND barcode_payload IS NOT NULL
      AND issue_date IS NOT NULL
      AND expiry_date IS NOT NULL
      AND progression_decision_projection_id IS NULL
      AND source_progression_decision_id IS NULL
      AND offer_letter_projection_id IS NULL
      AND source_registration_report_request_id IS NULL)
    OR
    (document_type = 'REGISTRATION_REPORT'
      AND source_registration_report_request_id IS NOT NULL
      AND owner_user_id IS NOT NULL
      AND registration_report_type IS NOT NULL
      AND registration_report_output_format IN ('PDF', 'CSV', 'XLSX')
      AND registration_report_scope_json IS NOT NULL
      AND jsonb_typeof(registration_report_scope_json) = 'object'
      AND registration_report_columns_json IS NOT NULL
      AND jsonb_typeof(registration_report_columns_json) = 'array'
      AND registration_report_rows_json IS NOT NULL
      AND jsonb_typeof(registration_report_rows_json) = 'array'
      AND progression_decision_projection_id IS NULL
      AND source_progression_decision_id IS NULL
      AND offer_letter_projection_id IS NULL
      AND source_student_identity_card_id IS NULL)
    OR (document_type='APPLICATION_FEE_RECEIPT' AND owner_user_id IS NOT NULL AND progression_decision_projection_id IS NULL
      AND source_progression_decision_id IS NULL AND offer_letter_projection_id IS NULL AND source_student_identity_card_id IS NULL AND source_registration_report_request_id IS NULL));
