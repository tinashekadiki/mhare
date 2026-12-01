-- Author: Tinashe K

ALTER TABLE generated_documents
  ADD COLUMN owner_user_id uuid,
  ADD COLUMN source_student_identity_card_id uuid,
  ADD COLUMN cardholder_name varchar(400),
  ADD COLUMN programme_code varchar(50),
  ADD COLUMN programme_name varchar(200),
  ADD COLUMN academic_unit_code varchar(50),
  ADD COLUMN academic_unit_name varchar(200),
  ADD COLUMN photo_document_id uuid,
  ADD COLUMN barcode_payload varchar(500),
  ADD COLUMN issue_date date,
  ADD COLUMN expiry_date date;

ALTER TABLE generated_documents_aud
  ADD COLUMN owner_user_id uuid,
  ADD COLUMN source_student_identity_card_id uuid,
  ADD COLUMN cardholder_name varchar(400),
  ADD COLUMN programme_code varchar(50),
  ADD COLUMN programme_name varchar(200),
  ADD COLUMN academic_unit_code varchar(50),
  ADD COLUMN academic_unit_name varchar(200),
  ADD COLUMN photo_document_id uuid,
  ADD COLUMN barcode_payload varchar(500),
  ADD COLUMN issue_date date,
  ADD COLUMN expiry_date date;

ALTER TABLE generated_documents DROP CONSTRAINT ck_generated_document_type;
ALTER TABLE generated_documents
  ADD CONSTRAINT ck_generated_document_type CHECK (
    document_type IN ('RESULT_SLIP', 'OFFER_LETTER', 'STUDENT_ID_CARD'));

ALTER TABLE generated_documents DROP CONSTRAINT ck_generated_document_source_kind;
ALTER TABLE generated_documents
  ADD CONSTRAINT ck_generated_document_source_kind CHECK (
    (document_type = 'RESULT_SLIP'
      AND progression_decision_projection_id IS NOT NULL
      AND source_progression_decision_id IS NOT NULL
      AND offer_letter_projection_id IS NULL
      AND source_student_identity_card_id IS NULL)
    OR
    (document_type = 'OFFER_LETTER'
      AND offer_letter_projection_id IS NOT NULL
      AND progression_decision_projection_id IS NULL
      AND source_progression_decision_id IS NULL
      AND source_student_identity_card_id IS NULL)
    OR
    (document_type = 'STUDENT_ID_CARD'
      AND source_student_identity_card_id IS NOT NULL
      AND owner_user_id IS NOT NULL
      AND student_id IS NOT NULL
      AND cardholder_name IS NOT NULL
      AND barcode_payload IS NOT NULL
      AND issue_date IS NOT NULL
      AND expiry_date IS NOT NULL
      AND progression_decision_projection_id IS NULL
      AND source_progression_decision_id IS NULL
      AND offer_letter_projection_id IS NULL));

CREATE UNIQUE INDEX uk_generated_student_identity_card_source
  ON generated_documents(source_student_identity_card_id, source_progression_decision_version)
  WHERE deleted_at IS NULL AND source_student_identity_card_id IS NOT NULL;
