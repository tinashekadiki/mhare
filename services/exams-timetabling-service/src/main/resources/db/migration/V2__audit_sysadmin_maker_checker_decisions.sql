-- Author: Tinashe K
-- Each key names a checker decision and its value is the authenticated Sysadmin UUID.

ALTER TABLE exam_timetable_generation_runs ADD COLUMN sysadmin_decisions jsonb NOT NULL DEFAULT '{}';
ALTER TABLE exam_timetable_generation_runs_aud ADD COLUMN sysadmin_decisions jsonb;

ALTER TABLE exam_timetable_generation_runs
    DROP CONSTRAINT ck_exam_timetable_actor_separation,
    ADD CONSTRAINT ck_exam_timetable_actor_separation CHECK (
        (reviewed_by_user_id IS NULL OR reviewed_by_user_id <> generated_by_user_id)
        AND (approved_by_user_id IS NULL OR (approved_by_user_id <> generated_by_user_id OR COALESCE(sysadmin_decisions ->> 'approval' = approved_by_user_id::text, false))
        AND (approved_by_user_id IS DISTINCT FROM reviewed_by_user_id OR COALESCE(sysadmin_decisions ->> 'approval' = approved_by_user_id::text, false)))
        AND (published_by_user_id IS NULL OR published_by_user_id <> generated_by_user_id
        AND published_by_user_id IS DISTINCT FROM reviewed_by_user_id
        AND published_by_user_id IS DISTINCT FROM approved_by_user_id)
    );
