-- Author: Tinashe K
-- Events TEST only. The former importer wrote an entire workbook in one Envers
-- revision. The single-record form never created two programmes in a transaction.
-- Cut off before the years-aware backend started on 18 December 2026.
WITH old_imports AS (
    SELECT creation.rev
    FROM programmes_aud creation JOIN revinfo history ON history.rev = creation.rev
    WHERE creation.revtype = 0
      AND history.revtstmp < extract(epoch FROM timestamptz '2026-12-18 17:12:45+00') * 1000
    GROUP BY creation.rev HAVING count(*) > 1
), corrected AS (
    UPDATE programmes p
       SET minimum_duration_periods = p.minimum_duration_periods * 2,
           maximum_duration_periods = p.maximum_duration_periods * 2,
           updated_at = now(), modified_by_user_id = NULL, version = p.version + 1,
           change_reason = 'Corrected original programme import durations from semesters to years.'
      FROM programmes_aud original JOIN old_imports ON old_imports.rev = original.rev
     WHERE p.id = original.id AND original.revtype = 0 AND p.deleted_at IS NULL
       AND p.minimum_duration_periods = original.minimum_duration_periods
       AND p.maximum_duration_periods = original.maximum_duration_periods
       AND NOT EXISTS (
           SELECT 1 FROM programmes_aud later
           WHERE later.id = p.id AND later.rev > original.rev
             AND (later.minimum_duration_periods IS DISTINCT FROM original.minimum_duration_periods
               OR later.maximum_duration_periods IS DISTINCT FROM original.maximum_duration_periods)
       )
    RETURNING p.*
), audit_revision AS (
    INSERT INTO revinfo (revtstmp, service_name, correlation_id, reason)
    SELECT (extract(epoch FROM now()) * 1000)::bigint, 'academic-setup-service',
           'events-test-programme-years-v9.1', change_reason FROM corrected LIMIT 1
    RETURNING rev
)
INSERT INTO programmes_aud (
    id, owning_academic_unit_id, programme_type_id, programme_level_id, code, name, award_name,
    minimum_duration_periods, maximum_duration_periods, status, legacy_programme_code,
    created_at, updated_at, created_by_user_id, modified_by_user_id, deleted_at,
    deleted_by_user_id, version, rev, revtype, change_reason
)
SELECT id, owning_academic_unit_id, programme_type_id, programme_level_id, code, name, award_name,
       minimum_duration_periods, maximum_duration_periods, status, legacy_programme_code,
       created_at, updated_at, created_by_user_id, modified_by_user_id, deleted_at,
       deleted_by_user_id, version, rev, 1, change_reason
FROM corrected CROSS JOIN audit_revision;
