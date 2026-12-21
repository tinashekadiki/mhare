package zw.ac.uz.emhare.academicsetup.catalogueimport;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import org.testcontainers.junit.jupiter.*;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.ObjectMapper;
import zw.ac.uz.emhare.academicsetup.application.AcademicSetupService;
import zw.ac.uz.emhare.academicsetup.domain.model.AcademicModule;
import zw.ac.uz.emhare.academicsetup.domain.model.Programme;
import zw.ac.uz.emhare.academicsetup.infrastructure.persistence.CatalogueCodeLookup;

/**
 * @author Tinashe K
 */
@Testcontainers
@SpringBootTest(
    properties = {
      "spring.security.oauth2.resourceserver.jwt.jwk-set-uri=http://localhost:65535/test-jwks",
      "spring.rabbitmq.listener.simple.auto-startup=false",
      "eureka.client.enabled=false",
      "emhare.imports.automatic=false"
    })
class CatalogueImportJobsTest {
  @Container
  static final PostgreSQLContainer database = new PostgreSQLContainer("postgres:18-alpine");

  @DynamicPropertySource
  static void properties(DynamicPropertyRegistry registry) {
    org.flywaydb.core.Flyway.configure()
        .dataSource(database.getJdbcUrl(), database.getUsername(), database.getPassword())
        .locations("classpath:db/migration")
        .load()
        .migrate();
    registry.add("spring.datasource.url", database::getJdbcUrl);
    registry.add("spring.datasource.username", database::getUsername);
    registry.add("spring.datasource.password", database::getPassword);
  }

  @Autowired AcademicSetupService setup;
  @Autowired CatalogueCodeLookup lookup;
  @Autowired CatalogueImportJobs jobs;
  @Autowired CatalogueImportWorker worker;
  @Autowired PlatformTransactionManager manager;
  @Autowired ObjectMapper json;
  @Autowired CatalogueImportService imports;
  @Autowired JdbcTemplate db;
  private final UUID actor = UUID.randomUUID();
  private final JwtAuthenticationToken user = identity(actor, "PROGRAMME_TYPE_CREATE");

  private static JwtAuthenticationToken identity(UUID actor, String permission) {
    return new JwtAuthenticationToken(
        Jwt.withTokenValue("test-credential")
            .header("alg", "none")
            .subject(UUID.randomUUID().toString())
            .claim("emhare_user_id", actor.toString())
            .build(),
        List.of(new SimpleGrantedAuthority("PERM_ACADEMIC_SETUP_" + permission)));
  }

  private CatalogueImportJobs.Job upload(String csv) {
    return jobs.preview(
        user,
        "programme-types",
        "types.csv",
        csv.getBytes(StandardCharsets.UTF_8),
        null,
        null,
        false,
        false);
  }

  @Test
  void previewIsPrivateAndPagedAndApplyCommitsOnlyOnceWithAudit() {
    var job = upload("code,name\nJAA,First\nJBB,Second");
    assertThat(job.state()).isEqualTo("QUEUED");
    assertThat(jobs.list(user, 0, 10, "tyPes").activeCount()).isOne();
    assertThat(jobs.list(identity(UUID.randomUUID(), "PROGRAMME_TYPE_CREATE"), 0, 10, "").items())
        .isEmpty();
    assertThatThrownBy(() -> jobs.status(identity(actor, "MODULE_CREATE"), job.id()))
        .isInstanceOf(ResponseStatusException.class);
    assertThatThrownBy(() -> jobs.apply(user, job.id(), ""))
        .isInstanceOf(IllegalArgumentException.class);
    worker.runNext();
    var preview = jobs.status(user, job.id());
    assertThat(preview.state()).isEqualTo("SUCCEEDED");
    assertThat(preview.completed()).isEqualTo(2);
    assertThat(preview.total()).isEqualTo(2);
    assertThat(preview.rowCount()).isEqualTo(2);
    assertThat(
            db.queryForObject(
                "select count(*) from programme_types where code in ('JAA','JBB')", Integer.class))
        .isZero();
    var result =
        jobs.rows(
            user,
            job.id(),
            "sample",
            0,
            1,
            Map.of("sort", "name", "direction", "desc", "filter.code", "J", "search", "Second"));
    assertThat(result.totalElements()).isOne();
    assertThat(result.items().toString()).contains("JBB");
    assertThat(jobs.rows(user, job.id(), "sample", 1, 1, Map.of()).items().toString())
        .contains("JBB");
    assertThatThrownBy(() -> jobs.apply(user, job.id(), "wrong"))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> jobs.skip(user, job.id()))
        .isInstanceOf(IllegalArgumentException.class);
    var confirmed = jobs.apply(user, job.id(), preview.digest());
    assertThat(jobs.apply(user, job.id(), preview.digest()).id()).isEqualTo(confirmed.id());
    assertThat(jobs.status(user, job.id()).appliedJobId()).isEqualTo(confirmed.id());
    worker.runNext();
    assertThat(jobs.status(user, confirmed.id()).state()).isEqualTo("SUCCEEDED");
    assertThat(
            db.queryForList(
                "select created_by_user_id from programme_types where code in ('JAA','JBB')",
                UUID.class))
        .containsExactly(actor, actor);
    assertThat(
            db.queryForObject(
                "select count(*) from programme_types_aud where code in ('JAA','JBB')",
                Integer.class))
        .isEqualTo(2);
    assertThat(jobs.list(user, 1, 1, "").items()).hasSize(1);
    assertThat(jobs.list(user, 0, 10, "").activeCount()).isZero();
  }

  @Test
  void importsPublishedWorkbooksAndReviewsExistingUnitsBeforeApplying() throws Exception {
    var importer = identity(actor, "UNIT_CREATE");
    for (var dataset : CatalogueDataset.values()) {
      importPublishedWorkbook(dataset);
    }
    assertThat(db.queryForObject("select count(*) from curriculum_modules", Integer.class)).isOne();
    var units = CatalogueDataset.UNITS.template;
    var mixed =
        jobs.preview(
            importer,
            "units",
            "units.csv",
            (units.exampleCsv() + "\nNEWDEPT,New Department,DEPT,SCI,,")
                .getBytes(StandardCharsets.UTF_8),
            null,
            null,
            false,
            false);
    worker.runNext();
    var invalid = jobs.status(importer, mixed.id());
    assertThat(invalid.errorCount()).isEqualTo(2);
    assertThat(invalid.canSkip()).isTrue();
    assertThat(jobs.rows(importer, mixed.id(), "errors", 1, 1, Map.of()).items().toString())
        .contains("BIO");
    assertThatThrownBy(() -> jobs.apply(importer, mixed.id(), ""))
        .isInstanceOf(IllegalArgumentException.class);
    var skip = jobs.skip(importer, mixed.id());
    assertThat(jobs.skip(importer, mixed.id()).id()).isEqualTo(skip.id());
    worker.runNext();
    var retained = jobs.status(importer, skip.id());
    assertThat(retained.errorCount()).isZero();
    assertThat(retained.skippedCount()).isEqualTo(2);
    assertThat(jobs.rows(importer, skip.id(), "skipped", 0, 1, Map.of()).items().toString())
        .contains("SCI");
    assertThat(retained.rowCount()).isOne();
    var saved = jobs.apply(importer, skip.id(), retained.digest());
    worker.runNext();
    assertThat(jobs.status(importer, saved.id()).rowCount()).isOne();
    assertThatThrownBy(() -> jobs.apply(importer, saved.id(), retained.digest()))
        .isInstanceOf(IllegalArgumentException.class);
    assertThat(
            db.queryForObject(
                "select actor_user_id from revinfo join academic_units_aud using(rev) where"
                    + " code='NEWDEPT'",
                UUID.class))
        .isEqualTo(actor);
  }

  private void importPublishedWorkbook(CatalogueDataset dataset) throws Exception {
    var template = dataset.template;
    var caller = identity(actor, template.permission().substring("ACADEMIC_SETUP_".length()));
    String name = template.path() + ".xlsx";
    byte[] contents =
        Files.readAllBytes(
            Path.of("../../apps/admin-portal/public/academic-import-templates", name));
    UUID scope = null;
    UUID programme = null;
    if (dataset == CatalogueDataset.VERSIONS || dataset == CatalogueDataset.PLACEMENTS) {
      programme = lookup.byCode(Programme.class, "BSBIO");
      scope = programme;
    }
    if (dataset == CatalogueDataset.PLACEMENTS) {
      setup.activateAcademicModule(lookup.byCode(AcademicModule.class, "BIO101"), 0);
      scope = lookup.draftVersion("BSBIO", "2027.1");
      UUID version = scope;
      assertThatThrownBy(
              () ->
                  jobs.preview(
                      caller,
                      template.path(),
                      name,
                      contents,
                      version,
                      UUID.randomUUID(),
                      false,
                      false))
          .isInstanceOf(IllegalArgumentException.class);
    }
    var review =
        jobs.preview(caller, template.path(), name, contents, scope, programme, false, false);
    worker.runNext();
    var ready = jobs.status(caller, review.id());
    assertThat(ready.state()).as("%s %s", name, ready.detail()).isEqualTo("SUCCEEDED");
    assertThat(ready.errorCount()).as(name).isZero();
    var applied = jobs.apply(caller, review.id(), ready.digest());
    worker.runNext();
    var result = jobs.status(caller, applied.id());
    assertThat(result.state()).as("%s %s", name, result.detail()).isEqualTo("SUCCEEDED");
    assertThat(result.completed()).isPositive().isEqualTo(ready.total());
    assertThat(jobs.rows(caller, applied.id(), "sample", 0, 25, Map.of()).items())
        .hasSize(ready.rowCount());
  }

  @Test
  void losingAClaimBeforeCompletionRollsBackEvenAfterTheRowsHaveBeenWritten() {
    var preview = upload("code,name\nLOST,Lost claim");
    worker.runNext();
    var apply = jobs.apply(user, preview.id(), jobs.status(user, preview.id()).digest());
    var rival = new TransactionTemplate(manager);
    rival.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    var processing = spy(imports);
    doAnswer(
            call -> {
              var result = call.callRealMethod();
              rival.executeWithoutResult(
                  tx ->
                      db.update(
                          "update catalogue_import_jobs set"
                              + " claim_id=gen_random_uuid(),updated_at=now()-interval '11 minutes'"
                              + " where id=?",
                          apply.id()));
              return result;
            })
        .when(processing)
        .process(any(), any(), any(), any(), any(), isNull(), anyBoolean(), anyBoolean(), any());
    new CatalogueImportWorker(db, json, processing, null, manager).runNext();
    assertThat(jobs.status(user, apply.id()).state()).isEqualTo("RUNNING");
    assertThat(
            db.queryForObject(
                "select count(*) from programme_types where code='LOST'", Integer.class))
        .isZero();
    worker.runNext();
    assertThat(jobs.status(user, apply.id()).state()).isEqualTo("SUCCEEDED");
    assertThat(
            db.queryForObject(
                "select count(*) from programme_types where code='LOST'", Integer.class))
        .isOne();
  }

  @Test
  void searchesActivityByDisplayedDatasetLabel() {
    var caller = identity(actor, "UNIT_TYPE_CREATE");
    jobs.preview(caller, "unit-types", "upload.csv", new byte[1], null, null, false, false);
    worker.runNext();
    assertThat(jobs.list(caller, 0, 10, "Hierarchy levels").items()).hasSize(1);
  }

  @Test
  void failedExpiredAndInterruptedTasksDoNotLoseOrDuplicateRecords() {
    var schedule = new CatalogueImportSchedule(worker);
    var bad = upload("invalid");
    schedule.process();
    assertThat(jobs.status(user, bad.id()).state()).isEqualTo("FAILED");
    assertThat(jobs.status(user, bad.id()).detail()).contains("template header");
    var obsolete = upload("code,name\nOLDER,Older");
    db.update(
        "update catalogue_import_jobs set state='RUNNING',attempts=3,updated_at=now()-interval '12"
            + " minutes' where id=?",
        obsolete.id());
    schedule.expire();
    assertThat(jobs.status(user, obsolete.id()).state()).isEqualTo("FAILED");
    var interrupted = upload("code,name\nNEWER,Newer");
    db.update(
        "update catalogue_import_jobs set state='RUNNING',attempts=1,updated_at=now()-interval '12"
            + " minutes' where id=?",
        interrupted.id());
    schedule.process();
    assertThat(jobs.status(user, interrupted.id()).state()).isEqualTo("SUCCEEDED");
    db.update(
        "update catalogue_import_jobs set expires_at=now()-interval '1 second' where id=?",
        interrupted.id());
    assertThatThrownBy(() -> jobs.status(user, interrupted.id()))
        .isInstanceOf(ResponseStatusException.class);
    schedule.expire();
    assertThat(
            db.queryForObject(
                "select count(*) from catalogue_import_rows where job_id=?",
                Integer.class,
                interrupted.id()))
        .isZero();
    schedule.process();
  }

  @Test
  void protectsEachResultsPageAndRejectsMismatchedDestinations() {
    var attempted = identity(actor, "CURRICULUM_MODULE_CREATE");
    assertThatThrownBy(
            () ->
                jobs.preview(
                    attempted,
                    "curriculum-modules",
                    "test.csv",
                    new byte[1],
                    UUID.randomUUID(),
                    UUID.randomUUID(),
                    false,
                    false))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(
            () -> jobs.preview(user, "units", "test.csv", new byte[1], null, null, false, false))
        .isInstanceOf(AccessDeniedException.class);
    assertThatThrownBy(() -> jobs.list(identity(actor, "UNRELATED"), 0, 10, ""))
        .isInstanceOf(AccessDeniedException.class);
    var job = upload("code,name\nONLY,Only");
    worker.runNext();
    assertThatThrownBy(
            () ->
                jobs.rows(
                    identity(UUID.randomUUID(), "PROGRAMME_TYPE_CREATE"),
                    job.id(),
                    "sample",
                    0,
                    25,
                    Map.of()))
        .isInstanceOf(ResponseStatusException.class);
    assertThatThrownBy(() -> jobs.rows(user, job.id(), "arbitrary", 0, 25, Map.of()))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> jobs.rows(user, job.id(), "sample", 0, 101, Map.of()))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> jobs.rows(user, job.id(), "sample", 0, 25, Map.of("sort", "contents")))
        .isInstanceOf(IllegalArgumentException.class);
    var correction = identity(actor, "PROGRAMME_UPDATE");
    var original =
        jobs.preview(
            correction,
            "programme-duration-corrections",
            "original.csv",
            "code,name\nTEST,Test".getBytes(StandardCharsets.UTF_8),
            null,
            null,
            false,
            false);
    worker.runNext();
    assertThat(jobs.status(correction, original.id()).detail()).contains("DurationPeriods");
  }

  @Test
  void measuresRealRowCheckpointsAndSortsTheEntirePreview() {
    var checkpoints = new ArrayList<String>();
    var counter = new CatalogueProgress((done, total) -> checkpoints.add(done + "/" + total));
    counter.start(100, 1);
    for (int i = 0; i < 100; i++) counter.reviewed();
    assertThat(checkpoints).containsExactly("1/101", "50/101", "100/101");
    var data = new StringBuilder("code,name\n");
    for (int i = 0; i < 100; i++) data.append("JOB" + i + ",Record " + i + "\n");
    var id = upload(data.toString()).id();
    worker.runNext();
    assertThat(jobs.status(user, id).completed()).isEqualTo(100);
    assertThat(
            jobs.rows(user, id, "sample", 0, 1, Map.of("sort", "rowNumber", "direction", "desc"))
                .items()
                .toString())
        .contains("JOB99");
  }

  @Test
  void simultaneousConfirmationsQueueOnlyOneApplyAndConflictsRollBackTheWholeFile()
      throws Exception {
    var job = upload("code,name\nRACEA,First record\nRACEB,Second record");
    worker.runNext();
    var source = jobs.status(user, job.id());
    var calls = new ArrayList<java.util.concurrent.Callable<UUID>>();
    for (int i = 0; i < 4; i++) calls.add(() -> jobs.apply(user, job.id(), source.digest()).id());
    var ids = new HashSet<UUID>();
    try (var executor = java.util.concurrent.Executors.newFixedThreadPool(4)) {
      for (var future : executor.invokeAll(calls)) ids.add(future.get());
    }
    assertThat(ids).hasSize(1);
    db.update(
        "insert into programme_types (id,code,name,status,created_at,updated_at,version)"
            + " values(gen_random_uuid(),'RACEB','Conflict','ACTIVE',now(),now(),0)");
    worker.runNext();
    assertThat(jobs.status(user, ids.iterator().next()).state()).isEqualTo("FAILED");
    assertThat(
            db.queryForObject(
                "select count(*) from programme_types where code='RACEA'", Integer.class))
        .isZero();
    assertThat(
            db.queryForObject("select name from programme_types where code='RACEB'", String.class))
        .isEqualTo("Conflict");
  }
}
