package zw.ac.uz.emhare.admissions.application;

import static org.junit.jupiter.api.Assertions.*;

import java.sql.DriverManager;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import tools.jackson.databind.ObjectMapper;
import zw.ac.uz.emhare.common.messaging.ConvertedApplicantPhoneEvent;

/**
 * @author Tinashe K
 */
@Testcontainers
class ConvertedApplicantPhoneMigrationTest {
  @Container
  static final PostgreSQLContainer database =
      new PostgreSQLContainer(DockerImageName.parse("postgres:18-alpine"));

  @Test
  void publishesOnlyConvertedContactsWithTheirOriginalIdentities() throws Exception {
    var flyway =
        Flyway.configure()
            .dataSource(database.getJdbcUrl(), database.getUsername(), database.getPassword());
    flyway.target("45").load().migrate();
    try (var connection =
            DriverManager.getConnection(
                database.getJdbcUrl(), database.getUsername(), database.getPassword());
        var statement = connection.createStatement()) {
      // Project only the columns relevant to this migration while keeping the actual outbox
      // constraints.
      statement.execute(
          """
CREATE TEMP TABLE applicants AS SELECT id, user_id, primary_phone, deleted_at FROM public.applicants WITH NO DATA;
CREATE TEMP TABLE applications AS SELECT id, applicant_id, deleted_at FROM public.applications WITH NO DATA;
CREATE TEMP TABLE offers AS SELECT id, application_id, status, converted_student_id, deleted_at FROM public.offers WITH NO DATA;
INSERT INTO applicants SELECT gen_random_uuid(),gen_random_uuid(),phone,NULL FROM (VALUES ('0771234567'),('  '),(NULL)) p(phone);
INSERT INTO applications SELECT gen_random_uuid(),id,NULL FROM applicants;
INSERT INTO offers SELECT gen_random_uuid(),a.id,status,gen_random_uuid(),removed FROM applications a
  CROSS JOIN (VALUES ('CONVERTED',NULL::timestamptz),('CONVERTED',now()),('ACCEPTED',NULL)) s(status,removed);
""");
      try (var migration =
          getClass()
              .getResourceAsStream("/db/migration/V46__publish_converted_applicant_phones.sql")) {
        assertNotNull(migration);
        statement.execute(
            new String(migration.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
      }
      try (var row =
          statement.executeQuery(
              """
SELECT e.*, o.id offer, o.converted_student_id student, p.user_id FROM integration_outbox e
JOIN offers o ON o.id::text=e.payload->>'offerId'
JOIN applications a ON a.id=o.application_id JOIN applicants p ON a.applicant_id=p.id
""")) {
        assertTrue(row.next());
        assertEquals(ConvertedApplicantPhoneEvent.EVENT, row.getString("routing_key"));
        assertEquals(row.getString("routing_key"), row.getString("event_type"));
        var event =
            new ObjectMapper()
                .readValue(row.getString("payload"), ConvertedApplicantPhoneEvent.class);
        assertEquals(1, event.schemaVersion());
        assertEquals(row.getObject("id"), event.eventId());
        assertEquals(row.getObject("offer"), event.offerId());
        assertEquals(row.getObject("student"), event.studentId());
        assertEquals(row.getObject("user_id"), event.userId());
        assertEquals("0771234567", event.primaryPhone());
        assertFalse(row.next());
      }
    }
  }
}
