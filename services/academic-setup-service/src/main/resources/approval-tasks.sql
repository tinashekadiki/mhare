-- Author: Tinashe K
select 'ACADEMIC_SETUP_PROGRAMME_VERSION_APPROVE', t.id, 'Approve programme version', concat_ws(' · ', p.code, t.version_code),
       '/operations/curriculum?programmeId=' || t.programme_id || '&versionId=' || t.id, t.updated_at, array[t.created_by_user_id]
from programme_versions t
join programmes p on p.id=t.programme_id and p.deleted_at is null
where t.deleted_at is null and t.status='DRAFT'
union all
select 'ACADEMIC_REGISTRATION_RULE_APPROVE', t.id, 'Approve module requirement', concat_ws(' · ', m.code, v.version_code),
       '/operations/academic-registration-rules?programmeId=' || v.programme_id, t.updated_at, array[t.created_by_user_id]
from curriculum_module_requirements t
join curriculum_modules c on c.id=t.curriculum_module_id and c.deleted_at is null
join modules m on m.id=c.module_id and m.deleted_at is null
join programme_versions v on v.id=c.programme_version_id and v.deleted_at is null
where t.deleted_at is null and t.status='DRAFT'
union all
select 'ACADEMIC_REGISTRATION_RULE_APPROVE', t.id, 'Approve offering policy', concat_ws(' · ', m.code, v.version_code),
       '/operations/academic-registration-rules?programmeId=' || v.programme_id, t.updated_at, array[t.created_by_user_id]
from module_offering_policies t
join curriculum_modules c on c.id=t.curriculum_module_id and c.deleted_at is null
join modules m on m.id=c.module_id and m.deleted_at is null
join programme_versions v on v.id=c.programme_version_id and v.deleted_at is null
where t.deleted_at is null and t.status='DRAFT'
