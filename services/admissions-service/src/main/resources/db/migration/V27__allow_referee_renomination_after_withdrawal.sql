-- Author: Tinashe K
-- Keep withdrawn nominations and their responses while permitting one current nomination per contact.
ALTER TABLE application_referee_nominations
    DROP CONSTRAINT uk_application_referee_nomination_referee;

CREATE UNIQUE INDEX uk_current_referee_nomination_contact
    ON application_referee_nominations (application_id, referee_id)
    WHERE is_current AND deleted_at IS NULL;
