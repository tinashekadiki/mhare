-- Author: Tinashe K
select 'COMMUNICATIONS_APPROVE', t.id, 'Approve communication', t.title,
       '/operations/communications', t.updated_at, array[t.authored_by_user_id]
from communication_item_versions t
join communication_items i on i.id=t.item_id and i.deleted_at is null
where t.deleted_at is null and t.workflow_status = 'IN_REVIEW'
