package zw.ac.uz.emhare.documentsreporting.document;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.io.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.function.BiConsumer;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.web.server.ResponseStatusException;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.*;
import zw.ac.uz.emhare.common.security.EmhareCurrentUser;
import zw.ac.uz.emhare.common.security.EmhareCurrentUserResolver;
import zw.ac.uz.emhare.documentsreporting.document.api.controller.OfferLetterExportController;
import zw.ac.uz.emhare.documentsreporting.document.infrastructure.persistence.OfferLetterExportAuditRepository;
import zw.ac.uz.emhare.documentsreporting.document.infrastructure.persistence.model.GeneratedDocument;
import zw.ac.uz.emhare.documentsreporting.infrastructure.persistence.projection.PublishedOfferLetterProjectionRepository;
import zw.ac.uz.emhare.documentsreporting.infrastructure.persistence.projection.model.PublishedOfferLetterProjection;

/**
 * @author Tinashe K
 */
@Testcontainers
class OfferLetterExportJobsTest {
  @Container static PostgreSQLContainer database = new PostgreSQLContainer("postgres:18-alpine");
  private final UUID actor = UUID.randomUUID(),
      intake = UUID.randomUUID(),
      programme = UUID.randomUUID();
  private final OfferLetterExportService files = mock(OfferLetterExportService.class);
  private final OfferLetterExportAuditRepository audits =
      mock(OfferLetterExportAuditRepository.class);
  private JdbcClient db;
  private org.springframework.jdbc.datasource.DataSourceTransactionManager transactions;
  private OfferLetterExportJobs jobs;

  @BeforeEach
  void setup() {
    var source =
        new DriverManagerDataSource(
            database.getJdbcUrl(), database.getUsername(), database.getPassword());
    Flyway.configure().dataSource(source).load().migrate();
    transactions = new org.springframework.jdbc.datasource.DataSourceTransactionManager(source);
    db = JdbcClient.create(source);
    db.sql("delete from offer_letter_export_jobs").update();
    jobs = new OfferLetterExportJobs(db, files, audits, transactions);
  }

  @Test
  void queuesOneWorkItemPerScopeAndGuardsDownloads() {
    var job = jobs.create(actor, intake, programme, "ZIP");
    assertEquals("QUEUED", job.state());
    assertThrows(ResponseStatusException.class, () -> jobs.create(actor, intake, programme, "ZIP"));
    assertEquals(0, jobs.list(UUID.randomUUID(), 0, 10, "").totalElements());
    assertEquals(1, jobs.list(actor, 0, 10, "zip").items().size());
    assertEquals(1, jobs.list(actor, 0, 10, "pdf").activeCount());
    assertThrows(ResponseStatusException.class, () -> jobs.download(actor, job.id()));
    assertEquals(
        404,
        assertThrows(ResponseStatusException.class, () -> jobs.status(UUID.randomUUID(), job.id()))
            .getStatusCode()
            .value());
    verifyNoInteractions(files);
  }

  @Test
  void persistedQueueGeneratesAndAuditsBothFormatsAndRefusesWithdrawnSources() throws Exception {
    var published = mock(PublishedOfferLetterProjectionRepository.class);
    var storage = mock(S3Client.class);
    var properties = mock(DocumentsStorageProperties.class);
    when(properties.bucket()).thenReturn("reports");
    var renderer = new OfferLetterExportService(published, storage, properties);
    var records = new ArrayList<PublishedOfferLetterProjection>();
    var document = mock(GeneratedDocument.class);
    when(document.getId()).thenReturn(UUID.randomUUID());
    when(document.getDocumentType()).thenReturn(GeneratedDocument.DocumentType.OFFER_LETTER);
    when(document.getStatus()).thenReturn(GeneratedDocument.Status.STORED);
    when(document.getStorageBucket()).thenReturn("docs");
    when(document.getStorageKey()).thenReturn("original");
    when(published
            .findTop2001ByIntakeIdAndProgrammeIdAndCurrentPublicationTrueAndOfferStatusNotOrderByApplicantNameAscApplicationNumberAscIdAsc(
                intake, programme, "WITHDRAWN"))
        .thenReturn(records);
    when(published.countByIntakeIdAndProgrammeIdAndCurrentPublicationTrueAndOfferStatusNot(
            intake, programme, "WITHDRAWN"))
        .thenReturn(10);
    var objects = new HashMap<String, byte[]>();
    try (var pdf = new PDDocument();
        var out = new ByteArrayOutputStream()) {
      pdf.addPage(new PDPage());
      pdf.save(out);
      objects.put("original", out.toByteArray());
    }
    String digest =
        HexFormat.of()
            .formatHex(MessageDigest.getInstance("SHA-256").digest(objects.get("original")));
    when(document.getChecksumSha256()).thenReturn(digest);
    for (int index = 0; index < 10; index++) {
      var row = mock(PublishedOfferLetterProjection.class);
      when(row.getId()).thenReturn(UUID.randomUUID());
      when(row.getApplicationNumber()).thenReturn("AP/" + index);
      when(row.getOfferNumber()).thenReturn("of" + index);
      when(row.getGeneratedDocument()).thenReturn(document);
      records.add(row);
    }
    when(storage.getObject(any(GetObjectRequest.class)))
        .thenAnswer(
            call -> {
              var key = call.<GetObjectRequest>getArgument(0).key();
              return new ResponseInputStream<>(
                  GetObjectResponse.builder().build(), new ByteArrayInputStream(objects.get(key)));
            });
    when(storage.putObject(any(PutObjectRequest.class), any(RequestBody.class)))
        .thenAnswer(
            call -> {
              String key = call.<PutObjectRequest>getArgument(0).key();
              try (var body =
                  call.<RequestBody>getArgument(1).contentStreamProvider().newStream()) {
                objects.put(key, body.readAllBytes());
              }
              return PutObjectResponse.builder().versionId("v1").build();
            });
    jobs = new OfferLetterExportJobs(db, renderer, audits, transactions);
    var resolver = mock(EmhareCurrentUserResolver.class);
    var authentication = mock(org.springframework.security.core.Authentication.class);
    when(resolver.fromAuthentication(authentication))
        .thenReturn(Optional.of(new EmhareCurrentUser(null, actor, null, null, null, Set.of())));
    var controller = new OfferLetterExportController(renderer, resolver, jobs);
    assertEquals(10, controller.preview(intake, programme).count());
    assertThrows(IllegalStateException.class, () -> controller.list(null, 0, 10, ""));
    assertThrows(
        IllegalArgumentException.class,
        () -> controller.create(authentication, intake, programme, "word"));
    for (String format : List.of("MERGED_PDF", "ZIP")) {
      var entry = controller.create(authentication, intake, programme, format);
      jobs.process();
      var ready = controller.status(authentication, entry.id());
      assertEquals("SUCCEEDED", ready.state());
      assertEquals(10, ready.completed());
      assertNotNull(ready.expiresAt());
      assertEquals(0, controller.list(authentication, 0, 10, "").activeCount());
      assertThrows(
          ResponseStatusException.class, () -> jobs.download(UUID.randomUUID(), entry.id()));
      var response = controller.download(authentication, entry.id());
      assertEquals("10", response.getHeaders().getFirst("X-Document-Count"));
      byte[] bytes = response.getBody();
      assertArrayEquals(bytes, controller.download(authentication, entry.id()).getBody());
      if (format.equals("ZIP")) {
        try (var zip = new java.util.zip.ZipInputStream(new ByteArrayInputStream(bytes))) {
          assertEquals("AP-0-of0.pdf", zip.getNextEntry().getName());
        }
      } else
        try (var pdf = org.apache.pdfbox.Loader.loadPDF(bytes)) {
          assertEquals(10, pdf.getNumberOfPages());
        }
      var removed = records.removeLast();
      assertEquals(
          409,
          assertThrows(ResponseStatusException.class, () -> jobs.download(actor, entry.id()))
              .getStatusCode()
              .value());
      records.add(removed);
      db.sql("update offer_letter_export_jobs set expires_at=now()-interval '1 hour'").update();
      assertThrows(ResponseStatusException.class, () -> jobs.download(actor, entry.id()));
      jobs.prune();
      assertEquals(0, jobs.list(actor, 0, 10, "").totalElements());
      assertEquals(
          "10",
          controller
              .export(authentication, intake, programme, format)
              .call()
              .getHeaders()
              .getFirst("X-Document-Count"));
    }
    verify(audits, times(4)).saveAndFlush(any());
    verify(storage, times(2)).deleteObject(any(DeleteObjectRequest.class));
    when(storage.headObject(any(HeadObjectRequest.class)))
        .thenReturn(HeadObjectResponse.builder().versionId("interrupted").build())
        .thenThrow(S3Exception.builder().statusCode(404).build())
        .thenThrow(S3Exception.builder().statusCode(500).build());
    renderer.remove(UUID.randomUUID(), null);
    verify(storage)
        .deleteObject(argThat((DeleteObjectRequest req) -> "interrupted".equals(req.versionId())));
    renderer.remove(UUID.randomUUID(), null);
    assertThrows(S3Exception.class, () -> renderer.remove(UUID.randomUUID(), null));
    when(document.getStatus()).thenReturn(GeneratedDocument.Status.FAILED);
    assertThrows(
        IllegalStateException.class, () -> renderer.render(intake, programme, "ZIP", (n, t) -> {}));
    when(document.getStatus()).thenReturn(GeneratedDocument.Status.STORED);
    when(document.getDocumentType()).thenReturn(GeneratedDocument.DocumentType.RESULT_SLIP);
    assertThrows(
        IllegalStateException.class, () -> renderer.render(intake, programme, "ZIP", (n, t) -> {}));
    when(document.getDocumentType()).thenReturn(GeneratedDocument.DocumentType.OFFER_LETTER);
    when(document.getChecksumSha256()).thenReturn("wrong");
    assertThrows(
        IllegalStateException.class, () -> renderer.render(intake, programme, "ZIP", (n, t) -> {}));
    records.addAll(Collections.nCopies(2001, records.getFirst()));
    assertThrows(
        OfferLetterExportService.ExportLimit.class,
        () -> renderer.render(intake, programme, "ZIP", (n, t) -> {}));
    records.clear();
    var job = jobs.create(actor, intake, programme, "ZIP");
    jobs.process();
    assertTrue(jobs.status(actor, job.id()).detail().contains("No current"));
  }

  @Test
  void workerStopsGracefullyAndSurvivesPollFailure() {
    var service = mock(OfferLetterExportJobs.class);
    doThrow(new IllegalStateException()).doNothing().when(service).process();
    var worker = new OfferLetterExportWorker(service);
    try {
      worker.start();
      verify(service, timeout(5000).atLeast(2)).process();
    } finally {
      worker.close();
    }
  }

  @Test
  void handlesUnversionedStorageBusyRendererAndLostClaims() {
    var job = jobs.create(actor, intake, programme, "ZIP");
    when(files.render(any(), any(), any(), any()))
        .thenAnswer(
            call -> {
              jobs.process();
              assertThrows(
                  ResponseStatusException.class,
                  () -> jobs.legacy(actor, intake, programme, "ZIP"));
              call.<BiConsumer<Integer, Integer>>getArgument(3).accept(0, 1);
              return new OfferLetterExportService.ExportFile(
                  new byte[] {1}, "application/zip", "letters.zip", "sum", 1, "fingerprint");
            });
    jobs.process();
    assertEquals("SUCCEEDED", jobs.status(actor, job.id()).state());
    var abandoned = jobs.create(actor, intake, programme, "ZIP");
    doAnswer(
            call -> {
              db.sql(
                      "update offer_letter_export_jobs set updated_at=now()-interval '30 minutes'"
                          + " where state='RUNNING'")
                  .update();
              jobs.prune();
              call.<BiConsumer<Integer, Integer>>getArgument(3).accept(1, 1);
              return null;
            })
        .when(files)
        .render(any(), any(), any(), any());
    jobs.process();
    assertEquals("FAILED", jobs.status(actor, abandoned.id()).state());
    verify(audits, times(1)).saveAndFlush(any());
    db.sql("update offer_letter_export_jobs set expires_at=now()").update();
    doThrow(new IllegalStateException()).doNothing().when(files).remove(any(), any());
    jobs.prune();
    assertEquals(
        1, db.sql("select count(*) from offer_letter_export_jobs").query(Integer.class).single());
    jobs.prune();
    assertEquals(
        0, db.sql("select count(*) from offer_letter_export_jobs").query(Integer.class).single());
  }

  @Test
  void failedAuditCannotPublishAnUnauditedBundle() {
    var entry = jobs.create(actor, intake, programme, "MERGED_PDF");
    when(files.render(any(), any(), any(), any()))
        .thenReturn(
            new OfferLetterExportService.ExportFile(
                new byte[] {1}, "application/pdf", "report.pdf", "checksum", 1, "source"));
    when(audits.saveAndFlush(any())).thenThrow(new IllegalStateException("private cause"));
    jobs.process();
    assertEquals("FAILED", jobs.status(actor, entry.id()).state());
    assertThrows(ResponseStatusException.class, () -> jobs.download(actor, entry.id()));
    assertEquals(
        0,
        db.sql("select count(*) from offer_letter_export_jobs where checksum is not null")
            .query(Integer.class)
            .single());
  }
}
