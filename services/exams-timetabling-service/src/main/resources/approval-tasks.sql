-- Author: Tinashe K
select 'EXAMS_SESSION_APPROVE', t.id, 'Approve exam session', concat_ws(' · ', t.code, t.name),
       '/operations/register-records/exam-sessions/' || t.id, t.updated_at, array[]::uuid[]
from exam_sessions t
where t.deleted_at is null and t.status='DRAFT'
union all
select 'EXAMS_REQUIREMENT_APPROVE', t.id, 'Approve exam requirement', concat_ws(' · ', t.module_code, t.module_name),
       '/operations/register-records/module-exam-requirements/' || t.id, t.updated_at, array[]::uuid[]
from module_exam_requirements t
where t.deleted_at is null and t.status='DRAFT'
union all
select 'EXAMS_TIMETABLE_DECIDE', t.id, 'Review exam timetable', t.run_number,
       '/operations/register-records/exam-timetable-runs/' || t.id, t.updated_at, array[]::uuid[]
from exam_timetable_generation_runs t
where t.deleted_at is null and t.status='GENERATED'
  and t.generated_by_user_id not in (:actor, coalesce(cast(:subject as uuid), :actor))
union all
select 'EXAMS_TIMETABLE_DECIDE', t.id, 'Approve exam timetable', t.run_number,
       '/operations/register-records/exam-timetable-runs/' || t.id, t.updated_at, array[t.generated_by_user_id, t.reviewed_by_user_id]
from exam_timetable_generation_runs t
where t.deleted_at is null and t.status='REVIEWED'
  and t.conflict_count=0
union all
select 'EXAMS_INCIDENT_DECIDE', t.id, 'Review exam incident', t.incident_number,
       '/operations/exam-invigilation', t.updated_at, array[]::uuid[]
from exam_incident_reports t
where t.deleted_at is null and t.status='REPORTED'
  and t.reported_by_user_id not in (:actor, coalesce(cast(:subject as uuid), :actor))
union all
select 'EXAMS_INCIDENT_DECIDE', t.id, 'Resolve exam incident', t.incident_number,
       '/operations/exam-invigilation', t.updated_at, array[t.reported_by_user_id, t.reviewed_by_user_id]
from exam_incident_reports t
where t.deleted_at is null and t.status='REVIEWED'
