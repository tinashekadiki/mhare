-- Author: Tinashe K
-- Preserve the full explanation accepted by the service when Envers writes at commit.
ALTER TABLE revinfo ALTER COLUMN reason TYPE varchar(1000);
