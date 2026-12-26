-- Author: Tinashe K
-- The service checks new selections against Core. Historical codes remain readable.
ALTER TABLE application_type_document_requirement_categories
    DROP CONSTRAINT ck_document_requirement_category_code,
    ADD CONSTRAINT ck_document_requirement_category_code CHECK (btrim(applicant_category_code) <> '');
ALTER TABLE application_fees
    DROP CONSTRAINT ck_application_fees_applicant_category,
    ADD CONSTRAINT ck_application_fees_applicant_category CHECK (btrim(applicant_category_code) <> '');
