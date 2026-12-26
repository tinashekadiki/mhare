-- Author: Tinashe K
-- Core lookup codes and Finance category codes allow up to 80 characters.
ALTER TABLE applicants ALTER COLUMN applicant_category_code TYPE varchar(80);
ALTER TABLE applicants_aud ALTER COLUMN applicant_category_code TYPE varchar(80);
ALTER TABLE application_fees ALTER COLUMN applicant_category_code TYPE varchar(80);
ALTER TABLE application_fees_aud ALTER COLUMN applicant_category_code TYPE varchar(80);
ALTER TABLE application_type_document_requirement_categories ALTER COLUMN applicant_category_code TYPE varchar(80);
ALTER TABLE application_type_document_requirement_categories_aud ALTER COLUMN applicant_category_code TYPE varchar(80);
ALTER TABLE application_document_requirement_snapshots ALTER COLUMN applicant_category_codes TYPE varchar(80)[];
ALTER TABLE application_document_requirement_snapshots_aud ALTER COLUMN applicant_category_codes TYPE varchar(80)[];
