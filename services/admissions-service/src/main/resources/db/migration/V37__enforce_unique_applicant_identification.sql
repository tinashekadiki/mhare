-- Author: Tinashe K
-- Keep the two existing source fields and audit history readable across rolling upgrades.
ALTER TABLE applicants
    ADD COLUMN identification_type varchar(16) GENERATED ALWAYS AS
        (CASE WHEN applicant_category_code = 'LOCAL' THEN 'NATIONAL_ID' ELSE 'PASSPORT' END) STORED,
    ADD COLUMN identification_number varchar(50) GENERATED ALWAYS AS
        (nullif(upper(regexp_replace(CASE WHEN applicant_category_code = 'LOCAL' THEN national_id_number
             ELSE passport_number END, '[-[:space:]]', '', 'g')), '')) STORED;
CREATE UNIQUE INDEX uk_applicants_identification_number ON applicants(identification_number);
