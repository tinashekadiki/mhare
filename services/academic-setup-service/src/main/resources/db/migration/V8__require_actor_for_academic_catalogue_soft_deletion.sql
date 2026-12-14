-- Author: Tinashe K
-- Preserve legacy rows while enforcing deletion metadata on new catalogue writes.
ALTER TABLE academic_units
    ADD CONSTRAINT ck_academic_units_deletion_actor
    CHECK ((deleted_at IS NULL) = (deleted_by_user_id IS NULL)) NOT VALID;

ALTER TABLE programmes
    ADD CONSTRAINT ck_programmes_deletion_actor
    CHECK ((deleted_at IS NULL) = (deleted_by_user_id IS NULL)) NOT VALID;

ALTER TABLE modules
    ADD CONSTRAINT ck_modules_deletion_actor
    CHECK ((deleted_at IS NULL) = (deleted_by_user_id IS NULL)) NOT VALID;
