package zw.ac.uz.emhare.coreidentity.authorization;

import static org.assertj.core.api.Assertions.assertThat;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Events TEST reconciliation must preserve the scope and lifetime of each grant. @author Tinashe K
 */
@Testcontainers
class LegacyRoleReconciliationMigrationTest {
  @Container
  static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:18-alpine");

  @Test
  void onlyCopiesEquivalentActiveGrantsAndPreservesPriorDecisions() {
    var source =
        new DriverManagerDataSource(
            POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
    Flyway.configure().dataSource(source).target("20").load().migrate();
    var database = new JdbcTemplate(source);
    database.execute(
        """
INSERT INTO users(id,username,email,display_name,status,keycloak_user_id,created_at,updated_at,version)
SELECT gen_random_uuid(),name,name||'@example.org',name,case when name='disabled' then 'DISABLED' else 'ACTIVE' end,gen_random_uuid(),now(),now(),0
FROM unnest(array['student','unit','disabled','expired','future','removed','officer','pending','prior','revoked','temporary','rejected']) name;

INSERT INTO user_role_assignments(id,user_id,role_id,academic_unit_id,starts_at,ends_at,deleted_at,created_at,updated_at,version)
SELECT gen_random_uuid(),u.id,r.id,case when username='unit' then gen_random_uuid() end,
       now()+case when username='future' then interval '2 days' else interval '-10 days' end,
       case when username='expired' then now()-interval '1 day' when username='unit' then now()+interval '1 week' end,
       case when username='removed' then now() end,now(),now(),0
FROM users u JOIN roles r ON r.code=case username when 'unit' then 'ACADEMIC_UNIT_STAFF' when 'officer' then 'ADMISSIONS_OFFICER' else 'APPLICANT' end
OR (username='student' AND r.code='STUDENT');

INSERT INTO authorization_assignments(id,principal_type,principal_reference,role_bundle_id,version_policy,scope_bindings,starts_at,ends_at,status,requested_by_user_id,created_at,updated_at,version)
SELECT gen_random_uuid(),'USER',u.id::text,r.id,'FLOATING',jsonb_build_object('self','SELF'),now()-interval '2 days',
       case when username='temporary' then now()-interval '1 day' end,
       case username when 'pending' then 'PENDING_APPROVAL' when 'revoked' then 'REVOKED' when 'rejected' then 'REJECTED' else 'ACTIVE' end,
       u.id,now(),now(),0
FROM users u JOIN roles r ON r.code='APPLICANT' WHERE username in ('pending','prior','revoked','temporary','rejected');
""");
    var original = database.queryForList("select * from user_role_assignments order by id");
    var existing = database.queryForList("select * from authorization_assignments order by id");
    var events =
        Flyway.configure()
            .dataSource(source)
            .locations("classpath:db/migration", "classpath:db/events-test")
            .target("20.1")
            .load();
    assertThat(events.migrate().migrationsExecuted).isEqualTo(1);
    assertThat(events.migrate().migrationsExecuted).isZero();
    assertThat(database.queryForList("select * from user_role_assignments order by id"))
        .isEqualTo(original);
    assertThat(database.queryForList("select * from authorization_assignments order by id"))
        .containsAll(existing)
        .hasSize(8);
    assertThat(
            database.queryForList(
                """
SELECT b.code FROM authorization_assignments a
JOIN user_role_assignments l ON l.id=a.id AND l.user_id::text=a.principal_reference AND l.role_id=a.role_bundle_id
JOIN authorization_role_bundles b ON b.id=l.role_id
JOIN authorization_assignments_aud history ON history.id=a.id and history.revtype=0
JOIN authorization_keycloak_sync_outbox event ON event.aggregate_id=a.id AND event.action_code='ASSIGN_CLIENT_ROLE' AND event.payload->>'roleCode'=b.code
WHERE a.starts_at=l.starts_at and a.ends_at is not distinct from l.ends_at and a.status='ACTIVE'
AND a.scope_bindings=case b.code when 'APPLICANT' then jsonb_build_object('self','SELF')
  when 'STUDENT' then jsonb_build_object('institution','INSTITUTION')
  else jsonb_build_object('academic_unit',l.academic_unit_id::text) end
""",
                String.class))
        .containsExactlyInAnyOrder("STUDENT", "APPLICANT", "ACADEMIC_UNIT_STAFF");
    assertThat(
            database.queryForList(
                "select permission_epoch from authorization_permission_epochs", Long.class))
        .containsExactlyInAnyOrder(1L, 2L);
  }
}
