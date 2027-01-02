-- Author: Tinashe K
select 'ASSESSMENT_RESULTS_SCHEME_APPROVE', t.id, 'Approve assessment scheme', concat_ws(' · ', t.name, t.scheme_version),
       '/operations/assessment-schemes', t.updated_at, array[]::uuid[]
from assessment_schemes t
where t.deleted_at is null and t.status='DRAFT'
union all
select 'ASSESSMENT_RESULTS_GRADING_APPROVE', t.id, 'Approve grading scheme', concat_ws(' · ', t.code, t.name),
       '/operations/register-records/grading-schemes/' || t.id, t.updated_at, array[]::uuid[]
from grading_schemes t
where t.deleted_at is null and t.status='DRAFT'
union all
select 'ASSESSMENT_RESULTS_RULE_SET_APPROVE', t.id, 'Approve progression rules', concat_ws(' · ', t.rule_code, t.rule_name),
       '/operations/register-records/progression-rule-sets/' || t.id, t.updated_at, array[]::uuid[]
from progression_rule_sets t
where t.deleted_at is null and t.status='DRAFT'
union all
select 'ASSESSMENT_RESULTS_AMENDMENT_APPROVE', t.id, 'Approve mark amendment', 'Mark ' || left(t.original_mark_id::text, 8),
       '/operations/register-records/mark-amendments/' || t.id, t.updated_at, array[t.requested_by_user_id]
from mark_amendment_requests t
where t.deleted_at is null and t.status='REQUESTED'
union all
select 'ASSESSMENT_RESULTS_BATCH_DECIDE', t.id, 'Moderate result batch', t.batch_number,
       '/operations/register-records/result-batches/' || t.id, t.updated_at, array[]::uuid[]
from result_batches t
where t.deleted_at is null and t.status='SUBMITTED'
  and t.submitted_by_user_id not in (:actor, coalesce(cast(:subject as uuid), :actor))
union all
select 'ASSESSMENT_RESULTS_BATCH_DECIDE', t.id, 'Approve result batch', t.batch_number,
       '/operations/register-records/result-batches/' || t.id, t.updated_at, array[t.submitted_by_user_id, t.moderated_by_user_id]
from result_batches t
where t.deleted_at is null and t.status='MODERATED'
union all
select 'ASSESSMENT_RESULTS_AMENDMENT_DECIDE', t.id, 'Review result correction', t.amendment_number,
       '/operations/result-corrections', t.updated_at, array[]::uuid[]
from published_result_amendments t
where t.deleted_at is null and t.status='REQUESTED'
  and t.requested_by_user_id not in (:actor, coalesce(cast(:subject as uuid), :actor))
union all
select 'ASSESSMENT_RESULTS_AMENDMENT_DECIDE', t.id, 'Approve result correction', t.amendment_number,
       '/operations/result-corrections', t.updated_at, array[t.requested_by_user_id, t.reviewed_by_user_id]
from published_result_amendments t
where t.deleted_at is null and t.status='REVIEWED'
union all
select 'ASSESSMENT_RESULTS_DECISION_DECIDE', t.id, 'Review progression decision', t.decision_number,
       '/operations/progression-decisions', t.updated_at, array[]::uuid[]
from student_overall_decisions t
where t.deleted_at is null and t.status='CALCULATED'
  and t.calculated_by_user_id not in (:actor, coalesce(cast(:subject as uuid), :actor))
union all
select 'ASSESSMENT_RESULTS_DECISION_DECIDE', t.id, 'Approve progression decision', t.decision_number,
       '/operations/progression-decisions', t.updated_at, array[t.calculated_by_user_id, t.reviewed_by_user_id]
from student_overall_decisions t
where t.deleted_at is null and t.status='REVIEWED'
