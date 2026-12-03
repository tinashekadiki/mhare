package zw.ac.uz.emhare.coreidentity.authorization;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * V16 bundled staff roles: area access plus related reads, earlier grants kept. @author Tinashe K
 */
@Testcontainers
class BundledStaffRolesMigrationTest {

  @Container
  static final PostgreSQLContainer POSTGRES =
      new PostgreSQLContainer(DockerImageName.parse("postgres:18-alpine"))
          .withDatabaseName("emhare_core_identity")
          .withUsername("emhare_service")
          .withPassword("emhare_test_password");

  static JdbcTemplate jdbcTemplate;

  @BeforeAll
  static void migrate() {
    Flyway.configure()
        .dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
        .locations("classpath:db/migration")
        .load()
        .migrate();
    jdbcTemplate =
        new JdbcTemplate(
            new DriverManagerDataSource(
                POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword()));
  }

  private static List<String> publishedPermissions(String roleCode) {
    return jdbcTemplate.queryForList(
        """
        SELECT DISTINCT capability.code
          FROM authorization_role_bundles bundle
          JOIN authorization_role_versions role_version
            ON role_version.id = bundle.current_published_version_id
           AND role_version.status = 'PUBLISHED'
          JOIN authorization_role_version_grants grant_record
            ON grant_record.role_version_id = role_version.id AND grant_record.deleted_at IS NULL
          JOIN authorization_capabilities capability ON capability.id = grant_record.capability_id
         WHERE bundle.code = ?
        """,
        String.class,
        roleCode);
  }

  @Test
  void admissionsOfficerRunsAdmissionsAndViewsRelatedAreas() {
    assertThat(publishedPermissions("ADMISSIONS_OFFICER"))
        .contains(
            "ADMISSIONS_APPLICATION_REVIEW",
            "ADMISSIONS_OFFER_MANAGE",
            "FINANCE_APPLICATION_PAYMENT_READ",
            "CORE_INSTITUTION_READ")
        .doesNotContain("ADMISSIONS_APPLICATION_APPLY", "FINANCE_PAYMENT_CAPTURE");
  }

  @Test
  void executiveViewerHoldsOnlyReadPermissions() {
    List<String> permissions = publishedPermissions("EXECUTIVE_VIEWER");

    assertThat(permissions).contains("CORE_AUDIT_READ", "CORE_INSTITUTION_READ");
    assertThat(permissions).allMatch(code -> code.endsWith("_READ"));
  }

  @Test
  void everyBundleIsPublishedAndQueuedForKeycloak() {
    List<String> bundles =
        List.of(
            "ADMISSIONS_OFFICER",
            "FAD",
            "ACADEMIC_ADMIN",
            "REGISTRY_OFFICER",
            "FINANCE_OFFICER",
            "ASSESSMENT_OFFICER",
            "EXAMS_OFFICER",
            "STUDENT_SERVICES_OFFICER",
            "COMMUNICATIONS_OFFICER",
            "EXECUTIVE_VIEWER");
    for (String roleCode : bundles) {
      assertThat(publishedPermissions(roleCode)).as(roleCode).isNotEmpty();
      Integer queued =
          jdbcTemplate.queryForObject(
              """
              SELECT count(*) FROM authorization_keycloak_sync_outbox
               WHERE action_code = 'SET_ROLE_PERMISSIONS' AND payload ->> 'roleCode' = ?
                 AND status = 'PENDING'
              """,
              Integer.class,
              roleCode);
      assertThat(queued).as(roleCode).isPositive();
    }
  }

  @Test
  void republishedRolesKeepTheirEarlierGrants() {
    Integer lostGrants =
        jdbcTemplate.queryForObject(
            """
            SELECT count(*)
              FROM authorization_role_bundles bundle
              JOIN authorization_role_versions previous
                ON previous.role_bundle_id = bundle.id AND previous.status = 'SUPERSEDED'
               AND previous.version_number = (
                   SELECT max(version_number) - 1 FROM authorization_role_versions
                    WHERE role_bundle_id = bundle.id)
              JOIN authorization_role_version_grants old_grant
                ON old_grant.role_version_id = previous.id AND old_grant.deleted_at IS NULL
             WHERE bundle.code IN ('ADMISSIONS_OFFICER', 'ACADEMIC_ADMIN', 'FINANCE_OFFICER')
               AND NOT EXISTS (
                   SELECT 1 FROM authorization_role_version_grants new_grant
                    WHERE new_grant.role_version_id = bundle.current_published_version_id
                      AND new_grant.capability_id = old_grant.capability_id)
            """,
            Integer.class);
    assertThat(lostGrants).isZero();
  }
}
