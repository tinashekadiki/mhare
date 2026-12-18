-- Author: Tinashe K
-- The catalogue importer preserves legacy identifiers. Manual creation still enforces five.
ALTER TABLE programmes
    DROP CONSTRAINT ck_programmes_code_length,
    ADD CONSTRAINT ck_programmes_code_length CHECK (char_length(code) <= 12);
