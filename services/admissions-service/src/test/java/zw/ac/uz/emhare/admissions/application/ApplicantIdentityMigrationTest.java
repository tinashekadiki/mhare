package zw.ac.uz.emhare.admissions.application;

import static org.junit.jupiter.api.Assertions.*;

import java.sql.DriverManager;
import java.sql.SQLException;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/** Events TEST identity resolution. @author Tinashe K */
@Testcontainers
class ApplicantIdentityMigrationTest {
  @Container
  static final PostgreSQLContainer DATABASE =
      new PostgreSQLContainer(DockerImageName.parse("postgres:18-alpine"));

  @Test
  void preservesSubmittedAccountAndAuditsDraftBeforeEnforcingUniqueness() throws Exception {
    var config =
        Flyway.configure()
            .dataSource(DATABASE.getJdbcUrl(), DATABASE.getUsername(), DATABASE.getPassword())
            .locations("classpath:db/migration", "classpath:db/events-test");
    config.target("36").load().migrate();
    try (var connection =
            DriverManager.getConnection(
                DATABASE.getJdbcUrl(), DATABASE.getUsername(), DATABASE.getPassword());
        var statement = connection.createStatement()) {
      statement.execute(
          """
          INSERT INTO applicants(id,user_id,applicant_number,applicant_category_code,first_name,last_name,
             primary_email,created_at,updated_at,version,national_id_number)
          SELECT gen_random_uuid(),gen_random_uuid(),ref,'LOCAL','Example','User',ref||'@example.test',
             now(),now(),3,number FROM (VALUES ('A000001','63-123456-A-01'), ('A000002','63123456a01')) person(ref,number)
          """);
      statement.execute(
          """
          INSERT INTO applications(id,applicant_id,application_type_id,application_number,payment_required,status,
             created_at,updated_at,version,intake_id,intake_code,intake_name,intake_starts_on,intake_ends_on,
             maximum_programme_choices,application_fee_policy_status,official_first_name,official_last_name)
          SELECT gen_random_uuid(),id,(select id from application_types limit 1),'OLD-'||applicant_number,false,
             CASE WHEN applicant_number='A000001' THEN 'SUBMITTED' ELSE 'DRAFT' END,now(),now(),1,
             gen_random_uuid(),'AUG2027','August',current_date,current_date+1,3,'LEGACY_UNSNAPSHOTTED',
             first_name,last_name FROM applicants
          """);
      config.target("latest").load().migrate();
      try (var result =
          statement.executeQuery(
              """
          SELECT application_number,national_id_number,a.version FROM applicants a
            JOIN applications b ON a.id=b.applicant_id ORDER BY application_number
          """)) {
        assertTrue(result.next());
        assertEquals("OLD-A000001", result.getString(1));
        assertEquals("63-123456-A-01", result.getString(2));
        assertEquals(3, result.getLong(3));
        assertTrue(result.next());
        assertEquals("OLD-A000002", result.getString(1));
        assertNull(result.getString(2));
        assertEquals(4, result.getLong(3));
      }
      try (var result =
          statement.executeQuery(
              """
          SELECT national_id_number FROM applicants_aud JOIN revinfo USING(rev)
          WHERE applicant_number='A000002' ORDER BY rev
          """)) {
        assertTrue(result.next());
        assertEquals("63123456a01", result.getString(1));
        assertTrue(result.next());
        assertNull(result.getString(1));
      }
      assertEquals(
          "23505",
          assertThrows(
                  SQLException.class,
                  () ->
                      statement.execute(
                          "UPDATE applicants SET national_id_number='63123456a01' WHERE applicant_number='A000002'"))
              .getSQLState());
      assertEquals(
          1,
          statement.executeUpdate(
              "UPDATE applicants SET national_id_number='63-123457-A-01' WHERE applicant_number='A000002'"));
    }
  }
}
