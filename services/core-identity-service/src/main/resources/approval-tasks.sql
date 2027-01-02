-- Author: Tinashe K
-- A role assignment and its request are one decision, including imported direct grants.
select 'CORE_AUTHORIZATION_APPROVE', r.id,
       case r.action_code
         when 'PUBLISH_ROLE_VERSION' then 'Publish role'
         when 'ACTIVATE_ASSIGNMENT' then 'Assign role'
         when 'EDIT_ASSIGNMENT' then 'Edit role assignment'
         when 'REVOKE_DIRECT_ASSIGNMENT' then 'Remove role'
         when 'REVOKE_ASSIGNMENT' then 'Remove role'
         else 'Review role change' end,
       concat_ws(' · ',coalesce(r.request_snapshot->>'roleName',r.request_snapshot->>'roleCode'),
          coalesce(u.display_name,case when r.request_snapshot->>'principalType'='GROUP'
            then r.request_snapshot->>'principalReference' end)),
       '/operations/authorization?tab=approvals&approvalId=' || r.id,
       r.requested_at, array[r.requested_by_user_id]
from authorization_approval_requests r
left join users u on r.request_snapshot->>'principalType'='USER'
  and u.id::text=r.request_snapshot->>'principalReference' and u.deleted_at is null
where r.deleted_at is null and r.status='PENDING'
  and (:override or not exists (select 1 from users maker where maker.id=r.requested_by_user_id
    and maker.keycloak_user_id=:subject))
union all
select 'CORE_WORKFLOW_TASK', t.id,t.title,t.task_reference,
       '/operations/core?tab=workflow',t.created_at,array[]::uuid[]
from workflow_tasks t
join users u on (u.id=:actor or (cast(:actor as uuid)=:subject and u.keycloak_user_id=:subject))
  and u.deleted_at is null and u.status='ACTIVE'
where t.deleted_at is null and (t.status='OPEN' or (t.status='CLAIMED' and t.claimed_by_user_id=u.id))
  and ((t.assignee_type='USER' and t.assigned_user_id=u.id)
    or (t.assignee_type='ROLE' and exists (
      select 1 from user_role_assignments a where a.user_id=u.id and a.role_id=t.assigned_role_id
        and a.deleted_at is null and a.starts_at<=now() and (a.ends_at is null or a.ends_at>now())
        and (t.scope_type='INSTITUTION' or a.academic_unit_id is null or a.academic_unit_id=t.academic_unit_id)
    )))
