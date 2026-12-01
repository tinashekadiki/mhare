-- Author: Tinashe K

ALTER TABLE generated_documents
  ALTER COLUMN programme_id DROP NOT NULL,
  ADD COLUMN source_registration_report_request_id uuid,
  ADD COLUMN registration_report_type varchar(50),
  ADD COLUMN registration_report_output_format varchar(10),
  ADD COLUMN registration_report_scope_json jsonb,
  ADD COLUMN registration_report_columns_json jsonb,
  ADD COLUMN registration_report_rows_json jsonb;

ALTER TABLE generated_documents_aud
  ADD COLUMN source_registration_report_request_id uuid,
  ADD COLUMN registration_report_type varchar(50),
  ADD COLUMN registration_report_output_format varchar(10),
  ADD COLUMN registration_report_scope_json jsonb,
  ADD COLUMN registration_report_columns_json jsonb,
  ADD COLUMN registration_report_rows_json jsonb;

ALTER TABLE generated_documents DROP CONSTRAINT ck_generated_document_type;
ALTER TABLE generated_documents
  ADD CONSTRAINT ck_generated_document_type CHECK (
    document_type IN ('RESULT_SLIP', 'OFFER_LETTER', 'STUDENT_ID_CARD', 'REGISTRATION_REPORT'));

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
      AND source_student_identity_card_id IS NULL));

ALTER TABLE generated_documents DROP CONSTRAINT ck_generated_document_storage;
ALTER TABLE generated_documents
  ADD CONSTRAINT ck_generated_document_storage CHECK (
    (status IN ('REQUESTED', 'GENERATING', 'FAILED') AND generated_at IS NULL)
    OR
    (status = 'STORED'
      AND storage_bucket IS NOT NULL
      AND storage_key IS NOT NULL
      AND content_type IN (
        'application/pdf',
        'text/csv; charset=UTF-8',
        'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet')
      AND checksum_sha256 IS NOT NULL
      AND length(checksum_sha256) = 64
      AND size_bytes > 0
      AND page_count > 0
      AND generated_at IS NOT NULL));

CREATE UNIQUE INDEX uk_generated_registration_report_request
  ON generated_documents(source_registration_report_request_id)
  WHERE deleted_at IS NULL AND source_registration_report_request_id IS NOT NULL;
