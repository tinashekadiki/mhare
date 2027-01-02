-- Author: Tinashe K
select 'DINING_PLAN_DECIDE', t.id, 'Approve dining plan', concat_ws(' · ', t.code, t.name),
       '/operations/register-records/dining-plans/' || t.id, t.updated_at, array[t.prepared_by_user_id]
from dining_plans t
where t.deleted_at is null and t.status='DRAFT'
union all
select 'DINING_ASSIGNMENT_DECIDE', t.id, 'Approve dining assignment', t.assignment_number,
       '/operations/dining-operations?tab=assignments', t.updated_at, array[t.prepared_by_user_id]
from student_dining_assignments t
where t.deleted_at is null and t.status='DRAFT'
union all
select 'DINING_SESSION_RECONCILE', t.id, 'Reconcile meal service', t.session_number,
       '/operations/dining-operations?tab=sessions', t.updated_at, array[t.opened_by_user_id]
from meal_service_sessions t
where t.deleted_at is null and t.status='CLOSED'
