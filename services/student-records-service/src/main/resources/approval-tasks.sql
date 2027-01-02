-- Author: Tinashe K
select 'STUDENT_RECORDS_LIFECYCLE_APPROVE', t.id, 'Decide student status change', concat_ws(' · ', s.student_number, t.request_type),
       '/operations/students', t.updated_at, array[t.requested_by_user_id]
from student_lifecycle_change_requests t
join students s on s.id=t.student_id and s.deleted_at is null
where t.deleted_at is null and t.request_status = 'PENDING'
union all
select 'STUDENT_RECORDS_REGISTRATION_WINDOW_APPROVE', t.id, 'Open registration window', concat_ws(' · ', t.code, t.name),
       '/operations/registration-governance', t.updated_at, array[t.requested_by_user_id]
from registration_windows t
where t.deleted_at is null and t.status='DRAFT'
union all
select 'STUDENT_RECORDS_REGISTRATION_OVERRIDE_APPROVE', t.id, 'Approve registration override', concat_ws(' · ', s.student_number, t.rule_code),
       '/operations/registration-governance', t.updated_at, array[t.requested_by_user_id]
from registration_overrides t
join students s on s.id=t.student_id and s.deleted_at is null
where t.deleted_at is null and t.status='REQUESTED'
union all
select 'STUDENT_RECORDS_AMENDMENT_APPROVE', t.id, 'Decide registration amendment', t.amendment_number::text,
       '/operations/registration-changes', t.updated_at, array[t.requested_by_user_id]
from registration_amendments t
where t.deleted_at is null and t.status='REQUESTED'
  and t.approval_required
union all
select d.required_capability, t.id, 'Review programme transfer', concat_ws(' · ', s.student_number, t.target_programme_code),
       '/operations/registration-changes', t.updated_at, array[t.requested_by_user_id]
from programme_transfer_requests t
join students s on s.id=t.student_id and s.deleted_at is null
join programme_transfer_decisions d on d.programme_transfer_request_id=t.id
  and d.decision_stage=t.current_decision_stage and d.deleted_at is null and d.status='PENDING'
where t.deleted_at is null and t.status in ('REQUESTED','IN_REVIEW')
  and d.required_capability in ('STUDENT_RECORDS_TRANSFER_DEPARTMENT_DECIDE',
      'STUDENT_RECORDS_TRANSFER_FACULTY_DECIDE','STUDENT_RECORDS_TRANSFER_CREDIT_EVALUATE',
      'STUDENT_RECORDS_TRANSFER_EXECUTE')
