-- Author: Tinashe K
-- Credentials contain authenticated ciphertext only. Database backups exclude the key.
ALTER TABLE application_payment_defaults
    ADD COLUMN iveri_credentials text,
    ADD COLUMN ecocash_credentials text,
    ADD COLUMN iveri_currencies varchar(255),
    ADD COLUMN ecocash_currencies varchar(255),
    ADD COLUMN iveri_logo_document_id uuid,
    ADD COLUMN ecocash_logo_document_id uuid,
    ADD COLUMN zimswitch_logo_document_id uuid;

ALTER TABLE application_payment_defaults_aud
    ADD COLUMN iveri_credentials text,
    ADD COLUMN ecocash_credentials text,
    ADD COLUMN iveri_currencies varchar(255),
    ADD COLUMN ecocash_currencies varchar(255),
    ADD COLUMN iveri_logo_document_id uuid,
    ADD COLUMN ecocash_logo_document_id uuid,
    ADD COLUMN zimswitch_logo_document_id uuid;
