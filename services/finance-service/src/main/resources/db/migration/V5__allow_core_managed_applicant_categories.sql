-- Author: Tinashe K
-- The service checks new selections against Core. Historical codes remain readable.
ALTER TABLE finance_fee_structures
    DROP CONSTRAINT ck_finance_fee_structure_applicant_category,
    ADD CONSTRAINT ck_finance_fee_structure_applicant_category CHECK (btrim(applicant_category_code) <> '');
