-- Author: Tinashe K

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
      AND academic_unit_code IS NOT NULL
      AND academic_unit_name IS NOT NULL
      AND barcode_payload IS NOT NULL
      AND issue_date IS NOT NULL
      AND expiry_date IS NOT NULL
      AND progression_decision_projection_id IS NULL
      AND source_progression_decision_id IS NULL
      AND offer_letter_projection_id IS NULL));
