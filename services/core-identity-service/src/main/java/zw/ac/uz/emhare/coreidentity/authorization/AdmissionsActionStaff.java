package zw.ac.uz.emhare.coreidentity.authorization;

import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Suggest only staff whose active assignments Core can verify without another user's token. @author
 * Tinashe K
 */
@Service
public class AdmissionsActionStaff {
  public enum Task {
    VERIFICATION,
    DOCUMENTS,
    PAYMENT,
    ELIGIBILITY,
    ACADEMIC_REVIEW,
    ADMISSION_DECISION,
    OFFER
  }

  private final JdbcClient jdbc;

  public AdmissionsActionStaff(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Transactional(readOnly = true)
  public List<String> names(Task task, UUID unit, UUID claimant, boolean research) {
    return jdbc.sql(STAFF)
        .param("task", task.name())
        .param("unit", unit, java.sql.Types.OTHER)
        .param("claimant", claimant, java.sql.Types.OTHER)
        .param("research", research)
        .query(String.class)
        .list();
  }

  // Do not infer group membership or realm administration from a role's name.
  private static final String STAFF =
      """
      with grants as (
        select a.user_id, p.code, a.academic_unit_id as unit_id,
               r.code='ACADEMIC_UNIT_STAFF' as unit_role
        from user_role_assignments a
        join roles r on r.id=a.role_id and r.deleted_at is null
        join role_permissions rp on rp.role_id=r.id and rp.deleted_at is null
        join permissions p on p.id=rp.permission_id and p.deleted_at is null
        where a.deleted_at is null and a.starts_at<=now() and (a.ends_at is null or a.ends_at>now())
        union all
        select u.id, c.code,
               case when s.scope_type='ACADEMIC_UNIT' then cast(a.scope_bindings ->> s.slot_key as uuid) end,
               s.scope_type='ACADEMIC_UNIT'
        from authorization_assignments a
        join users u on a.principal_type='USER' and a.principal_reference=u.id::text
        join authorization_role_bundles b on b.id=a.role_bundle_id and b.deleted_at is null and b.status='PUBLISHED'
        join authorization_role_versions v on v.id=case when a.version_policy='PINNED' then a.role_version_id
             else b.current_published_version_id end and v.status='PUBLISHED' and v.deleted_at is null
        join authorization_role_version_grants g on g.role_version_id=v.id and g.deleted_at is null
        join authorization_capabilities c on c.id=g.capability_id and c.deleted_at is null and c.is_assignable
        join authorization_role_scope_slots s on s.id=g.scope_slot_id and s.deleted_at is null
        where a.status='ACTIVE' and a.deleted_at is null and a.starts_at<=now() and (a.ends_at is null or a.ends_at>now())
          and (s.scope_type='INSTITUTION' or (s.scope_type='ACADEMIC_UNIT'
               and pg_input_is_valid(a.scope_bindings ->> s.slot_key, 'uuid')))
      ), staff as (
        select u.display_name, u.email, u.id,
               bool_or(code='ADMISSIONS_APPLICATION_REVIEW') as reviewer,
               bool_or(code='ADMISSIONS_CASE_READ' or (:research and code='ADMISSIONS_RESEARCH_CASE_READ')) as reader,
               bool_or(unit_role and unit_id=:unit and code='ADMISSIONS_ACADEMIC_UNIT_RECOMMEND') as academic,
               bool_or(code='ADMISSIONS_DECISION_MAKE' and (not unit_role or unit_id=:unit)) as decision_maker,
               array_agg(code) as permissions
        from grants join users u on u.id=grants.user_id
        where u.deleted_at is null and u.status='ACTIVE' and u.keycloak_user_id is not null
          and nullif(trim(u.display_name),'') is not null
          and (cast(:claimant as uuid) is null or u.id=:claimant)
        group by u.id
      )
      select concat(display_name, ' (', email, ')') from staff
      where case when :task='ACADEMIC_REVIEW' then academic
        else (reviewer or reader) and case :task
          when 'VERIFICATION' then reviewer or 'ADMISSIONS_QUALIFICATION_VERIFY'=any(permissions)
            or (:research and 'ADMISSIONS_RESEARCH_QUALIFICATION_VERIFY'=any(permissions))
          when 'DOCUMENTS' then reviewer or 'DOCUMENTS_APPLICATION_EVIDENCE_VERIFY'=any(permissions)
            or (:research and 'DOCUMENTS_RESEARCH_APPLICATION_EVIDENCE_VERIFY'=any(permissions))
          when 'PAYMENT' then 'FINANCE_APPLICATION_PAYMENT_READ'=any(permissions)
            and 'FINANCE_APPLICATION_PAYMENT_CONFIRM'=any(permissions)
          when 'ELIGIBILITY' then 'ADMISSIONS_ELIGIBILITY_REVIEW'=any(permissions)
          when 'ADMISSION_DECISION' then decision_maker
          when 'OFFER' then 'ADMISSIONS_OFFER_MANAGE'=any(permissions)
          else false end end
      order by lower(display_name), lower(email), id limit 5
      """;
}
