-- Author: Tinashe K
ALTER TABLE applicant_referees
    ADD COLUMN work_phone_number varchar(50),
    ADD COLUMN postal_address varchar(500);

ALTER TABLE applicant_referees_aud
    ADD COLUMN work_phone_number varchar(50),
    ADD COLUMN postal_address varchar(500);

ALTER TABLE application_referee_nominations
    ADD COLUMN normalized_work_phone_number varchar(50);

ALTER TABLE application_referee_nominations_aud
    ADD COLUMN normalized_work_phone_number varchar(50);
