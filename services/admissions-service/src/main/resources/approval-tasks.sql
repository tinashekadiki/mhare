-- Author: Tinashe K
select 'ADMISSIONS_SETUP_MANAGE', t.id, 'Approve entry requirements', t.version_code,
       '/operations/programme-requirements/' || t.id, t.updated_at, array[t.created_by_user_id]
from admission_requirement_sets t
where t.deleted_at is null and t.status='DRAFT'
union all
select 'ADMISSIONS_APPLICATION_REVIEW', t.id, 'Review name correction', a.application_number,
       '/operations/admissions/' || a.id, t.updated_at, array[]::uuid[]
from applicant_identity_name_corrections t
join applications a on a.id=t.application_id and a.deleted_at is null
where t.deleted_at is null and t.status='REQUESTED'
union all
select 'ADMISSIONS_DECISION_CORRECTION_APPROVE', t.id, 'Decide admission correction', a.application_number,
       '/operations/admissions/' || a.id, t.updated_at, array[t.requested_by]
from admission_decision_corrections t
join applications a on a.id=t.application_id and a.deleted_at is null
where t.deleted_at is null and t.state = 'PENDING'
  and (t.requested_by<>:staff or (:override and :staff=:actor))
  and ('ADMISSIONS_CASE_READ' in (:permissions) or 'ADMISSIONS_APPLICATION_REVIEW' in (:permissions)
       or (a.research_case and 'ADMISSIONS_RESEARCH_CASE_READ' in (:permissions)))
union all
select 'ADMISSIONS_CHOICE_CHANGE_DECIDE', t.id, 'Review programme choice change', a.application_number,
       '/operations/admissions/' || a.id, t.updated_at, array[]::uuid[]
from application_choice_changes t
join applications a on a.id=t.application_id and a.deleted_at is null
where t.deleted_at is null and t.outcome = 'PENDING'
  and ('ADMISSIONS_CASE_READ' in (:permissions) or 'ADMISSIONS_APPLICATION_REVIEW' in (:permissions)
       or (a.research_case and 'ADMISSIONS_RESEARCH_CASE_READ' in (:permissions)))
union all
select 'ADMISSIONS_APPLICATION_WITHDRAW', t.id, 'Review withdrawal', t.application_number,
       '/operations/admissions/' || t.id, t.updated_at, array[]::uuid[]
from applications t
where t.deleted_at is null and t.withdrawal_requested_at is not null and t.status not in ('CONVERTED','WITHDRAWN')
  and ('ADMISSIONS_CASE_READ' in (:permissions) or 'ADMISSIONS_APPLICATION_REVIEW' in (:permissions)
       or (t.research_case and 'ADMISSIONS_RESEARCH_CASE_READ' in (:permissions)))
union all
select 'STUDENT_RECORDS_ADMISSION_CORRECTION_CONFIRM', t.id, 'Confirm registry correction', a.application_number,
       '/operations/admission-correction-reviews?tab=registry', t.updated_at, array[]::uuid[]
from admission_decision_corrections t
join applications a on a.id=t.application_id and a.deleted_at is null
where t.deleted_at is null and t.state = 'AWAITING_REGISTRY'
union all
select 'FINANCE_ADMISSION_CORRECTION_CONFIRM', t.id, 'Confirm finance correction', a.application_number,
       '/operations/admission-correction-reviews?tab=finance', t.updated_at, array[]::uuid[]
from admission_decision_corrections t
join applications a on a.id=t.application_id and a.deleted_at is null
where t.deleted_at is null and t.state = 'AWAITING_FINANCE'
union all
select 'ADMISSIONS_DECISION_MAKE', t.id, 'Decide academic recommendation', concat_ws(' · ', a.application_number, c.programme_code),
       '/operations/admissions/' || a.id, t.updated_at, array[]::uuid[]
from academic_recommendations t
join academic_reviews r on r.id=t.academic_review_id and r.deleted_at is null
join application_programme_choices c on c.id=r.programme_choice_id and c.deleted_at is null
join applications a on a.id=r.application_id and a.deleted_at is null
where t.deleted_at is null and t.review_status = 'PENDING'
  and (:institutionDecisions or r.recommendation_academic_unit_id=any(cast(:decisionUnits as uuid[]))
       or exists (select 1 from unnest(cast(:decisionUnits as uuid[])) u(id)
         where r.hierarchy_path_json @> jsonb_build_array(jsonb_build_object('id',u.id))))
  and r.status='RECOMMENDED' and c.choice_status='UNDER_ACADEMIC_REVIEW'
  and a.status='UNDER_ACADEMIC_REVIEW'
union all
select 'ADMISSIONS_ACADEMIC_UNIT_RECOMMEND', t.id, 'Review programme choice',
       concat_ws(' · ', a.application_number, c.programme_code),
       '/operations/admissions/' || a.id, t.updated_at, array[]::uuid[]
from academic_reviews t
join application_programme_choices c on c.id=t.programme_choice_id and c.deleted_at is null
join applications a on a.id=t.application_id and a.deleted_at is null
where t.deleted_at is null and a.status='UNDER_ACADEMIC_REVIEW' and c.choice_status='UNDER_ACADEMIC_REVIEW'
  and (t.status in ('OPEN','RETURNED') or (t.status='CLAIMED' and t.claimed_by_user_id=:staff))
  and ((:allUnits and t.recommendation_academic_unit_id is not null)
    or t.recommendation_academic_unit_id=any(cast(:units as uuid[]))
    or exists (select 1 from unnest(cast(:units as uuid[])) u(id)
       where t.hierarchy_path_json @> jsonb_build_array(jsonb_build_object('id',u.id))))
union all
select case when 'ADMISSIONS_APPLICATION_REVIEW' in (:permissions) then 'ADMISSIONS_APPLICATION_REVIEW'
            when 'ADMISSIONS_QUALIFICATION_VERIFY' in (:permissions) then 'ADMISSIONS_QUALIFICATION_VERIFY'
            when a.research_case then 'ADMISSIONS_RESEARCH_QUALIFICATION_VERIFY' end,
       t.id, 'Verify qualification', concat_ws(' · ', a.application_number, t.level, t.year_written),
       '/operations/admissions/' || a.id, t.updated_at, array[]::uuid[]
from applicant_qualification_sittings t
join applications a on a.id=t.application_id and a.deleted_at is null
where t.deleted_at is null and t.verification_status='CAPTURED' and a.submitted_at is not null
  and a.status not in ('DRAFT','WITHDRAWN','CONVERTED')
union all
-- The latest response for a current nomination, as in currentInvitations.
select case when 'ADMISSIONS_APPLICATION_REVIEW' in (:permissions) then 'ADMISSIONS_APPLICATION_REVIEW'
            when 'ADMISSIONS_CASE_READ' in (:permissions) then 'ADMISSIONS_REFERENCE_VERIFY' end,
       t.id, 'Verify reference', a.application_number, '/operations/admissions/' || a.id,
       coalesce(t.submitted_at,a.updated_at), array[]::uuid[]
from (
  select distinct on (i.application_id, i.referee_id)
         i.application_id, i.id, i.status, i.review_decision, i.submitted_at
  from applicant_referee_invitations i
  join application_referee_nominations n on n.application_id=i.application_id
    and n.referee_id=i.referee_id and n.is_current and n.deleted_at is null
    and (n.id=i.nomination_id or (i.nomination_id is null and not exists (
      select 1 from application_referee_nominations previous
      where previous.application_id=n.application_id and previous.referee_id=n.referee_id
        and previous.id<>n.id)))
  where i.deleted_at is null
  order by i.application_id, i.referee_id, i.send_count desc, i.created_at desc, i.id desc
) t
join applications a on a.id=t.application_id and a.deleted_at is null
where t.status='SUBMITTED' and t.review_decision is null
union all
-- Research-only checkers use Admissions' current evidence links. General checkers
-- receive the document directly from Documents, never both copies.
select 'DOCUMENTS_RESEARCH_APPLICATION_EVIDENCE_VERIFY', t.document_id,
       'Verify research evidence', a.application_number, '/operations/admissions/' || a.id,
       coalesce(t.linked_at,t.updated_at), array[t.created_by_user_id]
from application_documents t
join applications a on a.id=t.application_id and a.research_case and a.deleted_at is null
where t.deleted_at is null and t.is_current and t.status='PENDING'
  and 'DOCUMENTS_APPLICATION_EVIDENCE_VERIFY' not in (:permissions)
  and 'ADMISSIONS_APPLICATION_REVIEW' not in (:permissions)
  and (t.requirement_code<>concat('QUALIFICATION_',t.document_id) or exists (
       select 1 from applicant_qualification_sittings s where s.application_id=t.application_id
       and s.document_id=t.document_id and s.deleted_at is null))
