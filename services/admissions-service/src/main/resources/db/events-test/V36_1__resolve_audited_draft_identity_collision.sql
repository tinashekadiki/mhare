-- Author: Tinashe K
-- Events TEST only. Resolve exactly one local draft/submitted conflict, never infer
-- ownership from record age or amend an account with a non-draft application.
LOCK TABLE applications, applicants IN SHARE ROW EXCLUSIVE MODE;
DO $$
DECLARE
    disputed_account uuid;
    snapshot_revision integer;
    phase text;
BEGIN
    WITH identities AS (
        SELECT id, applicant_category_code, deleted_at,
               nullif(upper(regexp_replace(CASE WHEN applicant_category_code = 'LOCAL'
                   THEN national_id_number ELSE passport_number END, '[-[:space:]]', '', 'g')), '') AS number
        FROM applicants
    ), conflicts AS (
        SELECT number FROM identities WHERE number IS NOT NULL GROUP BY number HAVING count(*) > 1
    ), pair AS (
        SELECT i.* FROM identities i JOIN conflicts USING (number)
    )
    SELECT draft.id INTO disputed_account
    FROM pair draft JOIN pair submitted ON draft.number = submitted.number AND draft.id <> submitted.id
    WHERE (SELECT count(*) FROM pair) = 2
      AND draft.applicant_category_code = 'LOCAL' AND submitted.applicant_category_code = 'LOCAL'
      AND draft.deleted_at IS NULL AND submitted.deleted_at IS NULL
      AND EXISTS (SELECT FROM applications WHERE applicant_id = draft.id AND status = 'DRAFT' AND deleted_at IS NULL)
      AND NOT EXISTS (SELECT FROM applications WHERE applicant_id = draft.id AND status <> 'DRAFT')
      AND EXISTS (SELECT FROM applications WHERE applicant_id = submitted.id AND status = 'SUBMITTED' AND deleted_at IS NULL);

    IF disputed_account IS NULL THEN
        RETURN;
    END IF;

    FOREACH phase IN ARRAY ARRAY['before', 'after'] LOOP
        IF phase = 'after' THEN
            UPDATE applicants SET national_id_number = NULL, version = version + 1,
                   updated_at = clock_timestamp(), modified_by_user_id = NULL
            WHERE id = disputed_account;
        END IF;
        INSERT INTO revinfo (revtstmp, service_name, reason)
        VALUES (floor(extract(epoch FROM clock_timestamp()) * 1000), 'admissions-service',
                'Events TEST V36.1 ' || phase || ' clearing duplicate national ID on draft-only account')
        RETURNING rev INTO snapshot_revision;

        INSERT INTO applicants_aud
        SELECT (jsonb_populate_record(NULL::applicants_aud, to_jsonb(a) ||
                 jsonb_build_object('rev', snapshot_revision, 'revtype', 1))).*
        FROM applicants a WHERE id = disputed_account;
    END LOOP;
END $$;
