-- Author: Tinashe K
select 'FINANCE_FEE_CATALOGUE_APPROVE', t.id, 'Activate fee item', concat_ws(' · ', t.code, t.name),
       '/operations/register-records/fee-catalogues/' || t.id, t.updated_at, array[t.prepared_by_user_id]
from finance_fee_catalogues t
where t.deleted_at is null and t.status='DRAFT'
union all
select 'FINANCE_FEE_PRICE_APPROVE', t.id, 'Approve fee price', concat_ws(' · ', c.code, t.rule_version),
       '/operations/register-records/fee-rules/' || t.id, t.updated_at, array[t.prepared_by_user_id]
from finance_fee_rules t
join finance_fee_catalogues c on c.id=t.fee_catalogue_id and c.deleted_at is null
where t.deleted_at is null and t.status='DRAFT'
  and t.rating_status='RATED' and c.status='ACTIVE' and t.fee_structure_id is null
union all
select 'FINANCE_FEE_STRUCTURE_APPROVE', t.id, 'Activate fee structure', concat_ws(' · ', t.code, t.name),
       '/operations/register-records/fee-structures/' || t.id, t.updated_at, array[t.prepared_by_user_id]
from finance_fee_structures t
where t.deleted_at is null and t.status='DRAFT'
  and exists (select 1 from finance_fee_rules r where r.fee_structure_id=t.id and r.deleted_at is null)
  and not exists (select 1 from finance_fee_rules r where r.fee_structure_id=t.id
    and r.deleted_at is null and r.rating_status='UNRATED')
union all
select 'FINANCE_STUDENT_DISCOUNT_APPROVE', t.id, 'Approve discount', concat_ws(' · ', t.code, t.name),
       '/operations/register-records/student-discount-rules/' || t.id, t.updated_at, array[t.prepared_by_user_id]
from finance_student_discount_rules t
where t.deleted_at is null and t.status='DRAFT'
union all
select 'FINANCE_CLEARANCE_POLICY_APPROVE', t.id, 'Activate clearance policy', concat_ws(' · ', t.code, t.name),
       '/operations/register-records/clearance-policies/' || t.id, t.updated_at, array[t.requested_by_user_id]
from student_financial_clearance_policies t
where t.deleted_at is null and t.status='DRAFT'
union all
select 'FINANCE_BILLING_POLICY_APPROVE', t.id, 'Activate billing policy', concat_ws(' · ', t.code, t.name),
       '/operations/register-records/billing-policies/' || t.id, t.updated_at, array[t.prepared_by_user_id]
from finance_billing_policies t
where t.deleted_at is null and t.status='DRAFT'
union all
select 'FINANCE_BILLING_EVENT_APPROVE', t.id, 'Approve billing event', t.event_number,
       '/operations/register-records/billing-events/' || t.id, t.updated_at, array[t.prepared_by_user_id]
from finance_billing_events t
where t.deleted_at is null and t.status='PENDING_APPROVAL'
union all
select 'FINANCE_CREDIT_NOTE_POST', t.id, 'Post credit note', t.credit_note_number,
       '/operations/register-records/credit-notes/' || t.id, t.updated_at, array[t.prepared_by_user_id]
from finance_credit_notes t
where t.deleted_at is null and t.status='DRAFT'
union all
select 'FINANCE_EXCHANGE_RATE_APPROVE', t.id, 'Approve exchange rate', concat_ws(' · ', t.source_currency_code, t.rate_to_base),
       '/operations/register-records/exchange-rates/' || t.id, t.updated_at, array[t.prepared_by_user_id]
from exchange_rates t
where t.deleted_at is null and t.status='DRAFT'
union all
select 'FINANCE_PAYMENT_RECONCILE', t.id, 'Reconcile payment', t.payment_number,
       '/operations/register-records/student-payments/' || t.id, t.updated_at, array[t.captured_by_user_id]
from student_account_payments t
where t.deleted_at is null and t.reconciliation_status = 'PENDING' and t.rating_status='RATED'
  and not exists (select 1 from student_payment_reversals r where r.payment_id=t.id and r.deleted_at is null)
