-- Author: Tinashe K
ALTER TABLE application_types ADD COLUMN reference_letter_required boolean NOT NULL DEFAULT false;
ALTER TABLE application_types_aud ADD COLUMN reference_letter_required boolean;
ALTER TABLE applications ADD COLUMN reference_letter_required boolean NOT NULL DEFAULT false;
ALTER TABLE applications_aud ADD COLUMN reference_letter_required boolean;
ALTER TABLE applicant_referee_invitations ADD COLUMN letter_document_id uuid, ADD COLUMN letter_file_name varchar(255),
    ADD CONSTRAINT ck_referee_letter_metadata CHECK ((letter_document_id IS NULL) = (letter_file_name IS NULL));
ALTER TABLE applicant_referee_invitations_aud ADD COLUMN letter_document_id uuid, ADD COLUMN letter_file_name varchar(255);
