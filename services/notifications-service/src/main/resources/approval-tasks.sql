-- Author: Tinashe K
select 'NOTIFICATIONS_TEMPLATE_DECIDE', t.id, 'Activate notification template', concat_ws(' · ', t.code, t.name),
       '/operations/register-records/notification-templates/' || t.id, t.updated_at, array[t.prepared_by_user_id]
from notification_templates t
where t.deleted_at is null and t.status='DRAFT'
