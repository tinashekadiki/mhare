-- Author: Tinashe K
select 'ACCOMMODATION_APPLICATION_PERIOD_DECIDE', t.id, 'Open application period', concat_ws(' · ', t.code, t.name),
       '/operations/register-records/accommodation-application-periods/' || t.id, t.updated_at, array[t.prepared_by_user_id]
from accommodation_application_periods t
where t.deleted_at is null and t.status='DRAFT'
union all
select 'ACCOMMODATION_RATE_DECIDE', t.id, 'Approve accommodation rate', concat_ws(' · ', p.code, t.rate_version),
       '/operations/accommodation-operations?tab=rates', t.updated_at, array[t.prepared_by_user_id]
from accommodation_rates t
join accommodation_application_periods p on p.id=t.application_period_id and p.deleted_at is null
where t.deleted_at is null and t.status='DRAFT'
  and t.rating_status='RATED'
union all
select 'ACCOMMODATION_ALLOCATION_APPROVE', t.id, 'Approve room allocation', t.allocation_number,
       '/operations/accommodation-operations?tab=allocations', t.updated_at, array[t.allocated_by_user_id]
from room_allocations t
where t.deleted_at is null and t.status='PROPOSED'
