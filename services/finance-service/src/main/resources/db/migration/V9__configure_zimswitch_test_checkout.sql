-- Author: Tinashe K
ALTER TABLE application_payment_defaults
    ADD COLUMN zimswitch boolean NOT NULL DEFAULT false,
    ADD COLUMN zimswitch_credentials text,
    ADD COLUMN zimswitch_currencies varchar(255);
ALTER TABLE application_payment_defaults_aud
    ADD COLUMN zimswitch boolean,
    ADD COLUMN zimswitch_credentials text,
    ADD COLUMN zimswitch_currencies varchar(255);
ALTER TABLE application_payment_provider_attempts ADD COLUMN checkout_id varchar(255);
ALTER TABLE application_payment_provider_attempts_aud ADD COLUMN checkout_id varchar(255);
CREATE UNIQUE INDEX uk_provider_checkout_id ON application_payment_provider_attempts (provider_code, checkout_id) WHERE checkout_id IS NOT NULL;
