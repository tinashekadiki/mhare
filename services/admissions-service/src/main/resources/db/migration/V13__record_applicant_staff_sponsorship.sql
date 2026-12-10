-- Author: Tinashe K
ALTER TABLE applicants
    ADD COLUMN staff_member boolean,
    ADD COLUMN staff_dependant boolean,
    ADD COLUMN staff_employee_number varchar(50),
    ADD COLUMN staff_relationship varchar(100);

ALTER TABLE applicants_aud
    ADD COLUMN staff_member boolean,
    ADD COLUMN staff_dependant boolean,
    ADD COLUMN staff_employee_number varchar(50),
    ADD COLUMN staff_relationship varchar(100);

-- This established category identifies a dependant. A staff sponsor alone does not.
UPDATE applicants SET staff_dependant = true WHERE sponsor_type_code = 'STAFF_DEPENDANT';
