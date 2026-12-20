package zw.ac.uz.emhare.documentsreporting;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Map;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import zw.ac.uz.emhare.documentsreporting.infrastructure.persistence.DocumentRegister;
import zw.ac.uz.emhare.documentsreporting.upload.UploadedDocumentService.EvidenceScope;

/**
 * @author Tinashe K
 */
@Testcontainers
class OfficialDocumentsMigrationTest {

  @Container
  private static final PostgreSQLContainer POSTGRESQL =
      new PostgreSQLContainer(DockerImageName.parse("postgres:18-alpine"))
          .withDatabaseName("emhare_documents_reporting")
          .withUsername("emhare_service")
          .withPassword("emhare_test_password");

  private Connection connection;

  @BeforeAll
  static void migrateDatabase() {
    Flyway.configure()
        .dataSource(POSTGRESQL.getJdbcUrl(), POSTGRESQL.getUsername(), POSTGRESQL.getPassword())
        .locations("classpath:db/migration")
        .load()
        .migrate();
  }

  @BeforeEach
  void openTransaction() throws SQLException {
    connection =
        DriverManager.getConnection(
            POSTGRESQL.getJdbcUrl(), POSTGRESQL.getUsername(), POSTGRESQL.getPassword());
    connection.setAutoCommit(false);
  }

  @AfterEach
  void rollBackAndCloseConnection() throws SQLException {
    if (connection != null) {
      connection.rollback();
      connection.close();
    }
  }

  @Test
  void createsOfficialResultProjectionDocumentAndInboxTables() throws SQLException {
    try (PreparedStatement statement =
            connection.prepareStatement(
                """
                SELECT count(*) FROM information_schema.tables
                WHERE table_schema='public' AND table_name IN (
                    'published_result_projections', 'progression_decision_projections',
                    'progression_decision_result_projections', 'generated_documents',
                    'integration_inbox', 'uploaded_documents', 'integration_outbox')
                """);
        ResultSet results = statement.executeQuery()) {
      results.next();
      assertEquals(7, results.getInt(1));
    }
  }

  @Test
  void createsEnversAuditTablesForEveryReportingBusinessTable() throws SQLException {
    try (PreparedStatement statement =
            connection.prepareStatement(
                """
                SELECT count(*) FROM information_schema.tables
                WHERE table_schema='public' AND table_name IN (
                    'published_result_projections_aud', 'progression_decision_projections_aud',
                    'progression_decision_result_projections_aud', 'generated_documents_aud',
                    'uploaded_documents_aud')
                """);
        ResultSet results = statement.executeQuery()) {
      results.next();
      assertEquals(5, results.getInt(1));
    }
  }

  @Test
  void createsOcrExtractionBusinessAndAuditTables() throws SQLException {
    try (PreparedStatement statement =
            connection.prepareStatement(
                """
                SELECT count(*) FROM information_schema.tables
                WHERE table_schema='public' AND table_name IN (
                    'document_ocr_extractions', 'document_ocr_extractions_aud')
                """);
        ResultSet results = statement.executeQuery()) {
      results.next();
      assertEquals(2, results.getInt(1));
    }
  }

  @Test
  void createsUniqueCurrentProjectionAndGenerationQueueIndexes() throws SQLException {
    try (PreparedStatement statement =
            connection.prepareStatement(
                """
                SELECT count(*) FROM pg_indexes
                WHERE schemaname='public' AND indexname IN (
                    'uk_result_projection_current_scope',
                    'uk_progression_projection_current_scope',
                    'idx_generated_document_work_queue',
                    'idx_uploaded_documents_verification_queue',
                    'idx_documents_outbox_dispatch')
                """);
        ResultSet results = statement.executeQuery()) {
      results.next();
      assertEquals(5, results.getInt(1));
    }
  }

  @Test
  void storesOfferLetterContentAsAnImmutableJsonSnapshot() throws SQLException {
    try (PreparedStatement statement =
            connection.prepareStatement(
                """
                SELECT data_type FROM information_schema.columns
                WHERE table_schema='public' AND table_name='offer_letter_projections'
                  AND column_name='content_snapshot'
                """);
        ResultSet results = statement.executeQuery()) {
      results.next();
      assertEquals("jsonb", results.getString(1));
    }
    try (PreparedStatement statement =
            connection.prepareStatement(
                """
                SELECT is_nullable FROM information_schema.columns
                WHERE table_schema='public' AND table_name='offer_letter_projections'
                  AND column_name='content_snapshot'
                """);
        ResultSet results = statement.executeQuery()) {
      results.next();
      assertEquals("NO", results.getString(1));
    }
  }

  @Test
  void enforcesUploadedDocumentVerificationEvidenceAndImmutableContent() throws SQLException {
    String documentId = "10000000-0000-4000-8000-000000000001";
    try (PreparedStatement insert =
        connection.prepareStatement(
            """
            INSERT INTO uploaded_documents (
                id, owner_type, owner_id, document_type_code, original_file_name,
                storage_bucket, storage_key, mime_type, file_size_bytes, checksum_sha256,
                uploaded_by_user_id, uploaded_at, verification_status,
                created_at, updated_at, version
            ) VALUES (
                ?::uuid, 'APPLICATION', '20000000-0000-4000-8000-000000000001',
                'NATIONAL_ID', 'identity.pdf', 'documents', 'uploads/identity.pdf',
                'application/pdf', 100, repeat('a', 64),
                '30000000-0000-4000-8000-000000000001', now(), 'PENDING', now(), now(), 0
            )
            """)) {
      insert.setString(1, documentId);
      assertEquals(1, insert.executeUpdate());
    }

    var reader = register();
    var own =
        new EvidenceScope(
            UUID.fromString("30000000-0000-4000-8000-000000000001"), false, false, false);
    var another = new EvidenceScope(UUID.randomUUID(), false, false, false);
    var admin = new EvidenceScope(UUID.randomUUID(), true, false, false);
    var reviewer = new EvidenceScope(UUID.randomUUID(), true, true, true);
    assertEquals(
        1,
        reader.uploads(own, 0, 25, Map.of("filter.originalFileName", "identity")).totalElements());
    assertEquals(
        "identity.pdf",
        reader
            .uploads(reviewer, 0, 25, Map.of("status", "PENDING", "id", documentId))
            .items()
            .getFirst()
            .originalFileName());
    assertEquals(0, reader.uploads(another, 0, 25, Map.of()).totalElements());
    assertEquals(0, reader.uploads(admin, 0, 25, Map.of()).totalElements());
    var target =
        Map.of(
            "ownerType",
            "APPLICATION",
            "ownerId",
            "20000000-0000-4000-8000-000000000001",
            "documentTypeCode",
            "NATIONAL_ID",
            "excludeRejected",
            "true");
    assertEquals(1L, reader.uploads(own, 0, 1, target).totalElements());
    assertEquals(0L, reader.uploads(another, 0, 1, target).totalElements());
    var mismatch = new java.util.HashMap<>(target);
    mismatch.put("replacesDocumentId", UUID.randomUUID().toString());
    assertEquals(0L, reader.uploads(own, 0, 1, mismatch).totalElements());
    assertEquals(1L, reader.uploadCounts(own).statuses().get("PENDING"));
    assertEquals(0, reader.uploadCounts(another).statuses().size());
    try (PreparedStatement verify =
        connection.prepareStatement(
            """
            UPDATE uploaded_documents
            SET verification_status='VERIFIED',
                verified_by_user_id='40000000-0000-4000-8000-000000000001',
                verified_at=now(), updated_at=now(), version=1
            WHERE id=?::uuid
            """)) {
      verify.setString(1, documentId);
      assertEquals(1, verify.executeUpdate());
    }

    try (PreparedStatement mutateContent =
        connection.prepareStatement(
            """
            UPDATE uploaded_documents SET owner_id='50000000-0000-4000-8000-000000000001'
            WHERE id=?::uuid
            """)) {
      mutateContent.setString(1, documentId);
      org.junit.jupiter.api.Assertions.assertThrows(
          SQLException.class, mutateContent::executeUpdate);
    }
  }

  @Test
  void acceptsInstitutionOwnedBrandAssets() throws SQLException {
    try (PreparedStatement insert =
        connection.prepareStatement(
            """
            INSERT INTO uploaded_documents (
                id, owner_type, owner_id, document_type_code, original_file_name,
                storage_bucket, storage_key, mime_type, file_size_bytes, checksum_sha256,
                uploaded_by_user_id, uploaded_at, verification_status,
                created_at, updated_at, version
            ) VALUES (
                '10000000-0000-4000-8000-000000000002', 'INSTITUTION',
                '20000000-0000-4000-8000-000000000002', 'INSTITUTION_LOGO',
                'institution-logo.png', 'documents', 'uploads/institution/logo.png',
                'image/png', 100, repeat('b', 64),
                '30000000-0000-4000-8000-000000000002', now(), 'PENDING', now(), now(), 0
            )
            """)) {
      assertEquals(1, insert.executeUpdate());
    }
  }

  @Test
  void acceptsOneVersionedPhotoBearingStudentIdentityCardDocument() throws SQLException {
    String sourceCardId = "10000000-0000-4000-8000-000000000031";
    insertStudentIdentityCardDocument(
        "10000000-0000-4000-8000-000000000032", sourceCardId, "SID-R260001A-V1");

    SQLException duplicate =
        assertThrows(
            SQLException.class,
            () ->
                insertStudentIdentityCardDocument(
                    "10000000-0000-4000-8000-000000000033",
                    sourceCardId,
                    "SID-R260001A-V1-DUPLICATE"));

    assertEquals("23505", duplicate.getSQLState());
  }

  @Test
  void acceptsOneImmutableRegistrationReportSnapshotPerRequest() throws SQLException {
    String requestId = "10000000-0000-4000-8000-000000000041";
    insertRegistrationReport(
        "10000000-0000-4000-8000-000000000042", requestId, "REG-REGISTRATION_PROGRESS-1");

    SQLException duplicate =
        assertThrows(
            SQLException.class,
            () ->
                insertRegistrationReport(
                    "10000000-0000-4000-8000-000000000043",
                    requestId,
                    "REG-REGISTRATION_PROGRESS-2"));

    assertEquals("23505", duplicate.getSQLState());
  }

  private void insertRegistrationReport(String documentId, String requestId, String documentNumber)
      throws SQLException {
    try (PreparedStatement insert =
        connection.prepareStatement(
            """
            INSERT INTO generated_documents (
                id, document_number, document_type, owner_user_id,
                source_progression_decision_version, source_registration_report_request_id,
                registration_report_type, registration_report_output_format,
                registration_report_scope_json, registration_report_columns_json,
                registration_report_rows_json, template_code, template_version, status,
                requested_at, generation_attempt_count, next_generation_attempt_at,
                created_at, updated_at, version)
            VALUES (
                ?::uuid, ?, 'REGISTRATION_REPORT',
                '30000000-0000-4000-8000-000000000041', 1, ?::uuid,
                'REGISTRATION_PROGRESS', 'CSV', '{}'::jsonb,
                '[\"Student number\"]'::jsonb,
                '[{\"Student number\":\"R260001A\"}]'::jsonb,
                'REGISTRATION-REPORT-REGISTRATION_PROGRESS', 1, 'REQUESTED',
                now(), 0, now(), now(), now(), 0)
            """)) {
      insert.setString(1, documentId);
      insert.setString(2, documentNumber);
      insert.setString(3, requestId);
      assertEquals(1, insert.executeUpdate());
    }
  }

  private void insertStudentIdentityCardDocument(
      String documentId, String sourceCardId, String documentNumber) throws SQLException {
    try (PreparedStatement insert =
        connection.prepareStatement(
            """
            INSERT INTO generated_documents (
                id, document_number, document_type, student_id, owner_user_id,
                student_number, programme_id, programme_version_id,
                source_progression_decision_version, source_student_identity_card_id,
                cardholder_name, programme_code, programme_name, academic_unit_code,
                academic_unit_name, photo_document_id, barcode_payload, issue_date, expiry_date,
                template_code, template_version, status, requested_at,
                generation_attempt_count, next_generation_attempt_at,
                created_at, updated_at, version)
            VALUES (
                ?::uuid, ?, 'STUDENT_ID_CARD',
                '20000000-0000-4000-8000-000000000031',
                '30000000-0000-4000-8000-000000000031', 'R260001A',
                '40000000-0000-4000-8000-000000000031',
                '50000000-0000-4000-8000-000000000031', 1, ?::uuid,
                'Tariro Moyo', 'BSC-COMP', 'BSc Computer Science', 'SCI',
                'Faculty of Science', '60000000-0000-4000-8000-000000000031',
                'EMHARE:STUDENT:R260001A:V1', DATE '2026-09-02', DATE '2030-09-02',
                'OFFICIAL-STUDENT-IDENTITY-CARD', 1, 'REQUESTED', now(), 0, now(),
                now(), now(), 0)
            """)) {
      insert.setString(1, documentId);
      insert.setString(2, documentNumber);
      insert.setString(3, sourceCardId);
      assertEquals(1, insert.executeUpdate());
    }
  }

  private DocumentRegister register() {
    return new DocumentRegister(
        JdbcClient.create(new SingleConnectionDataSource(connection, true)));
  }

  @Test
  void pagesOfficialRecordMetadataWithoutReadingReportPayloads() throws Exception {
    var reader = register();
    String first = UUID.randomUUID().toString();
    insertRegistrationReport(first, UUID.randomUUID().toString(), "REP-1");
    insertStudentIdentityCardDocument(
        UUID.randomUUID().toString(), UUID.randomUUID().toString(), "CARD-2");
    var rows = reader.official(1, 1, Map.of("sort", "documentNumber", "direction", "desc"));
    assertEquals(2, rows.totalElements());
    assertEquals("R260001A", rows.items().getFirst().studentNumber());
    assertEquals("BSc Computer Science", rows.items().getFirst().decisionLabel());
    assertEquals(
        "CSV",
        reader
            .official(0, 1, Map.of("search", "progress", "id", first))
            .items()
            .getFirst()
            .decisionCode());
    assertEquals(
        0,
        reader
            .official(0, 1, Map.of("academicPeriodId", UUID.randomUUID().toString()))
            .totalElements());
    assertEquals(0, reader.official(0, 1, Map.of("status", "STORED")).totalElements());
    assertEquals(2L, reader.officialCounts().statuses().get("REQUESTED"));
    assertEquals(0, reader.officialCounts().retryAvailable());
    assertThrows(IllegalArgumentException.class, () -> reader.official(0, 101, Map.of()));
    assertThrows(
        IllegalArgumentException.class, () -> reader.official(0, 25, Map.of("sort", "payload")));
  }
}
