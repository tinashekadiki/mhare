package zw.ac.uz.emhare.admissions.application;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/** Verifies evidence placement, category, and award migrations. @author Tinashe K */
@Testcontainers
class EvidenceCaptureMigrationTest {

  private static final UUID APPLICATION_TYPE_ID =
      UUID.fromString("52bcf463-e519-4f36-b7ea-38fdfb48ea08");

  @Container
  private static final PostgreSQLContainer POSTGRESQL =
      new PostgreSQLContainer(DockerImageName.parse("postgres:18-alpine"))
          .withDatabaseName("emhare_admissions")
          .withUsername("emhare_service")
          .withPassword("emhare_test_password");

  @BeforeAll
  static void migrateDatabase() throws Exception {
    Flyway.configure()
        .dataSource(POSTGRESQL.getJdbcUrl(), POSTGRESQL.getUsername(), POSTGRESQL.getPassword())
        .locations("classpath:db/migration")
        .target("9")
        .load()
        .migrate();
    seedOriginalDefaultDocumentRequirements();
    Flyway.configure()
        .dataSource(POSTGRESQL.getJdbcUrl(), POSTGRESQL.getUsername(), POSTGRESQL.getPassword())
        .locations("classpath:db/migration")
        .load()
        .migrate();
  }

  @Test
  void createsCaptureMetadataAndQualificationAwardColumnsWithAuditParity() throws Exception {
    assertEquals(1, countColumn("application_type_document_requirements", "capture_section_code"));
    assertEquals(
        1, countColumn("application_type_document_requirements_aud", "capture_section_code"));
    assertEquals(
        1, countColumn("application_document_requirement_snapshots", "applicant_category_codes"));
    assertEquals(
        1,
        countColumn("application_document_requirement_snapshots_aud", "applicant_category_codes"));
    assertEquals(1, countColumn("applicant_qualification_sittings", "award_type_code"));
    assertEquals(1, countColumn("applicant_qualification_sittings_aud", "award_type_code"));
  }

  @Test
  void createsCategoryApplicabilityBusinessAndAuditTables() throws Exception {
    assertEquals(1, countTable("application_type_document_requirement_categories"));
    assertEquals(1, countTable("application_type_document_requirement_categories_aud"));
  }

  @Test
  void replacesTheGenericIdentityPlaceholderWithCategoryScopedEvidence() throws Exception {
    assertEquals(0, countRequirements("IDENTITY_DOCUMENT", true));
    assertEquals(1, countRequirements("NATIONAL_ID", true));
    assertEquals(1, countRequirements("BIRTH_CERTIFICATE", true));
    assertEquals(1, countRequirements("PASSPORT", true));
    assertEquals(1, countCategories("NATIONAL_ID", "LOCAL"));
    assertEquals(1, countCategories("BIRTH_CERTIFICATE", "LOCAL"));
    assertEquals(1, countCategories("PASSPORT", "SADC"));
    assertEquals(1, countCategories("PASSPORT", "INTERNATIONAL"));
    assertEquals(1, countCategories("PASSPORT", "CLE"));
    assertEquals(40, sortOrder("ACADEMIC_QUALIFICATION_EVIDENCE"));
  }

  private static void seedOriginalDefaultDocumentRequirements() throws Exception {
    try (Connection connection =
        DriverManager.getConnection(
            POSTGRESQL.getJdbcUrl(), POSTGRESQL.getUsername(), POSTGRESQL.getPassword())) {
      try (PreparedStatement statement =
          connection.prepareStatement(
              """
              INSERT INTO application_types (
                  id, code, name, requires_employment_history, requires_referees, is_active,
                  created_at, updated_at, version
              ) VALUES (?, 'MIGRATION-IDENTITY', 'Migration identity route', false, false, false,
                  now(), now(), 0)
              """)) {
        statement.setObject(1, APPLICATION_TYPE_ID);
        statement.executeUpdate();
      }
      try (PreparedStatement statement =
          connection.prepareStatement(
              """
              INSERT INTO application_type_document_requirements (
                  id, application_type_id, requirement_code, requirement_name, is_required,
                  capture_section_code, sort_order, is_active, created_at, updated_at, version
              ) VALUES
                  (gen_random_uuid(), ?, 'IDENTITY_DOCUMENT', 'Identity document', true,
                      'PERSONAL_DETAILS', 10, true, now(), now(), 0),
                  (gen_random_uuid(), ?, 'ACADEMIC_QUALIFICATION_EVIDENCE',
                      'Academic qualification evidence', true, 'QUALIFICATIONS', 20, true,
                      now(), now(), 0)
              """)) {
        statement.setObject(1, APPLICATION_TYPE_ID);
        statement.setObject(2, APPLICATION_TYPE_ID);
        statement.executeUpdate();
      }
    }
  }

  private int countRequirements(String requirementCode, boolean active) throws Exception {
    try (Connection connection = connection();
        PreparedStatement statement =
            connection.prepareStatement(
                """
                SELECT count(*) FROM application_type_document_requirements
                WHERE application_type_id = ? AND requirement_code = ? AND is_active = ?
                    AND deleted_at IS NULL
                """)) {
      statement.setObject(1, APPLICATION_TYPE_ID);
      statement.setString(2, requirementCode);
      statement.setBoolean(3, active);
      try (ResultSet result = statement.executeQuery()) {
        result.next();
        return result.getInt(1);
      }
    }
  }

  private int countCategories(String requirementCode, String categoryCode) throws Exception {
    try (Connection connection = connection();
        PreparedStatement statement =
            connection.prepareStatement(
                """
                SELECT count(*)
                FROM application_type_document_requirement_categories category
                JOIN application_type_document_requirements requirement
                  ON requirement.id = category.document_requirement_id
                WHERE requirement.application_type_id = ?
                  AND requirement.requirement_code = ?
                  AND category.applicant_category_code = ?
                  AND category.deleted_at IS NULL
                """)) {
      statement.setObject(1, APPLICATION_TYPE_ID);
      statement.setString(2, requirementCode);
      statement.setString(3, categoryCode);
      try (ResultSet result = statement.executeQuery()) {
        result.next();
        return result.getInt(1);
      }
    }
  }

  private int sortOrder(String requirementCode) throws Exception {
    try (Connection connection = connection();
        PreparedStatement statement =
            connection.prepareStatement(
                """
                SELECT sort_order FROM application_type_document_requirements
                WHERE application_type_id = ? AND requirement_code = ? AND deleted_at IS NULL
                """)) {
      statement.setObject(1, APPLICATION_TYPE_ID);
      statement.setString(2, requirementCode);
      try (ResultSet result = statement.executeQuery()) {
        result.next();
        return result.getInt(1);
      }
    }
  }

  private int countColumn(String tableName, String columnName) throws Exception {
    try (Connection connection = connection();
        PreparedStatement statement =
            connection.prepareStatement(
                """
                SELECT count(*) FROM information_schema.columns
                WHERE table_schema = 'public' AND table_name = ? AND column_name = ?
                """)) {
      statement.setString(1, tableName);
      statement.setString(2, columnName);
      try (ResultSet result = statement.executeQuery()) {
        result.next();
        return result.getInt(1);
      }
    }
  }

  private int countTable(String tableName) throws Exception {
    try (Connection connection = connection();
        PreparedStatement statement =
            connection.prepareStatement(
                """
                SELECT count(*) FROM information_schema.tables
                WHERE table_schema = 'public' AND table_name = ?
                """)) {
      statement.setString(1, tableName);
      try (ResultSet result = statement.executeQuery()) {
        result.next();
        return result.getInt(1);
      }
    }
  }

  private Connection connection() throws Exception {
    return DriverManager.getConnection(
        POSTGRESQL.getJdbcUrl(), POSTGRESQL.getUsername(), POSTGRESQL.getPassword());
  }
}
