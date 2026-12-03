-- Author: Tinashe K
ALTER TABLE exam_incident_reports ADD COLUMN sysadmin_decisions jsonb NOT NULL DEFAULT '{}';
ALTER TABLE exam_incident_reports_aud ADD COLUMN sysadmin_decisions jsonb;

ALTER TABLE exam_incident_reports
    DROP CONSTRAINT ck_exam_incident_actor_separation,
    ADD CONSTRAINT ck_exam_incident_actor_separation CHECK (
        (reviewed_by_user_id IS NULL OR reviewed_by_user_id <> reported_by_user_id)
        AND (
            resolved_by_user_id IS NULL
            OR (resolved_by_user_id <> reported_by_user_id AND resolved_by_user_id IS DISTINCT FROM reviewed_by_user_id)
            OR COALESCE(sysadmin_decisions ->> 'resolution' = resolved_by_user_id::text, false)
        )
    );
