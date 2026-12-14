package zw.ac.uz.emhare.academicsetup.catalogueimport;

import static org.assertj.core.api.Assertions.*;
import static zw.ac.uz.emhare.academicsetup.catalogueimport.CatalogueDataset.*;
import static zw.ac.uz.emhare.academicsetup.catalogueimport.CatalogueImportService.Mode.*;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.LocalDate;
import java.util.*;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.*;
import org.testcontainers.postgresql.PostgreSQLContainer;
import zw.ac.uz.emhare.academicsetup.api.controller.CatalogueImportController;
import zw.ac.uz.emhare.academicsetup.api.controller.CompactRegisterController;
import zw.ac.uz.emhare.academicsetup.api.model.AcademicSetupRequests.CreateAcademicYear;
import zw.ac.uz.emhare.academicsetup.api.model.AcademicSetupRequests.UpdateAcademicYear;
import zw.ac.uz.emhare.academicsetup.application.AcademicSetupService;
import zw.ac.uz.emhare.academicsetup.domain.model.AcademicModule;
import zw.ac.uz.emhare.academicsetup.domain.model.AcademicUnit;
import zw.ac.uz.emhare.academicsetup.domain.model.Programme;
import zw.ac.uz.emhare.academicsetup.infrastructure.persistence.CatalogueCodeLookup;
import zw.ac.uz.emhare.common.persistence.RecordAuditView;

/**
 * Uses the deployed Flyway schema and the actual service, permission interceptor and
 * Envers. @author Tinashe K
 */
@Testcontainers
@SpringBootTest(
    properties = {
      "spring.security.oauth2.resourceserver.jwt.jwk-set-uri=http://localhost:65535/test-jwks",
      "spring.rabbitmq.listener.simple.auto-startup=false",
      "eureka.client.enabled=false"
    })
class CatalogueDatabaseImportTest {
  @Container
  static final PostgreSQLContainer database = new PostgreSQLContainer("postgres:18-alpine");

  @DynamicPropertySource
  static void properties(DynamicPropertyRegistry registry) {
    Flyway.configure()
        .dataSource(database.getJdbcUrl(), database.getUsername(), database.getPassword())
        .locations("classpath:db/migration")
        .load()
        .migrate();
    registry.add("spring.datasource.url", database::getJdbcUrl);
    registry.add("spring.datasource.username", database::getUsername);
    registry.add("spring.datasource.password", database::getPassword);
  }

  @Autowired CatalogueImportService imports;
  @Autowired CatalogueImportController controller;
  @Autowired JdbcTemplate db;
  @Autowired AcademicSetupService setup;
  @Autowired CompactRegisterController register;
  @Autowired CatalogueCodeLookup lookup;

  @Test
  void allowsOnlyAcademicCalendarStaffAndReturnsStoredRevisionChanges() {
    LocalDate start = LocalDate.of(2199, 1, 1);
    LocalDate end = LocalDate.of(2199, 12, 31);
    var year = setup.createAcademicYear(new CreateAcademicYear("2199", start, end));
    setup.updateAcademicYear(
        year.id(),
        new UpdateAcademicYear(
            "2199 revised", start, end, "Align the training calendar", year.version()));

    try {
      SecurityContextHolder.getContext()
          .setAuthentication(new UsernamePasswordAuthenticationToken("applicant", "", List.of()));
      assertThatThrownBy(() -> register.readAcademicYears("academic-years", year.id(), true))
          .isInstanceOf(AccessDeniedException.class);

      SecurityContextHolder.getContext()
          .setAuthentication(
              new UsernamePasswordAuthenticationToken(
                  "calendar-staff",
                  "",
                  List.of(new SimpleGrantedAuthority("PERM_ACADEMIC_SETUP_YEAR_UPDATE"))));
      var details = register.readAcademicYears("academic-years", year.id(), false);
      assertThat(details.details().title()).isEqualTo("2199 revised");
      assertThat(details.audit()).isNull();
      var history = register.readAcademicYears("academic-years", year.id(), true).audit();
      assertThat(history.entries())
          .extracting(RecordAuditView.Entry::action)
          .containsExactly("Academic year updated", "Academic year created");
      assertThat(history.entries().getFirst().changes())
          .contains(new RecordAuditView.Change("Name", "2199", "2199 revised"));
    } finally {
      SecurityContextHolder.clearContext();
    }
  }

  static byte[] csv(String s) {
    return s.getBytes(StandardCharsets.UTF_8);
  }

  int count(String table) {
    return db.queryForObject("select count(*) from " + table, Integer.class);
  }

  CatalogueImportService.Result importFile(CatalogueDataset dataset, byte[] bytes, UUID scopeId)
      throws IOException {
    var file = new MockMultipartFile("file", "example.xlsx", "application/octet-stream", bytes);
    SecurityContextHolder.getContext()
        .setAuthentication(
            new UsernamePasswordAuthenticationToken(
                "test-staff",
                "",
                List.of(new SimpleGrantedAuthority("PERM_" + dataset.template.permission()))));
    try {
      var preview = submit(dataset, file, PREVIEW, "", scopeId);
      assertThat(preview.mode()).isEqualTo(PREVIEW);
      return submit(dataset, file, APPLY, preview.digest(), scopeId);
    } finally {
      SecurityContextHolder.clearContext();
    }
  }

  private CatalogueImportService.Result submit(
      CatalogueDataset dataset,
      MockMultipartFile file,
      CatalogueImportService.Mode mode,
      String digest,
      UUID scopeId)
      throws IOException {
    return switch (dataset) {
      case UNIT_TYPES -> controller.unitTypes(file, mode, digest);
      case UNITS -> controller.units(file, mode, digest, scopeId, false);
      case PROGRAMME_LEVELS -> controller.programmeLevels(file, mode, digest);
      case PROGRAMME_TYPES -> controller.programmeTypes(file, mode, digest);
      case MODULES -> controller.modules(file, mode, digest, scopeId);
      case PROGRAMMES -> controller.programmes(file, mode, digest, scopeId);
      case VERSIONS -> controller.versions(file, mode, digest, scopeId);
      case PLACEMENTS -> controller.placements(file, mode, digest, scopeId);
    };
  }

  @Test
  void importsThePublishedTemplatesWithoutActivatingOrOverwritingExistingRecords()
      throws Exception {
    for (var dataset : CatalogueDataset.values()) {
      var template = dataset.template;
      var manual =
          CatalogueFileReader.read("t.csv", csv(template.exampleCsv()), template.columns());
      var bytes =
          Files.readAllBytes(
              Path.of(
                  "../../apps/admin-portal/public/academic-import-templates",
                  template.path() + ".xlsx"));
      assertThat(CatalogueFileReader.read("t.xlsx", bytes, template.columns())).isEqualTo(manual);
      if (dataset == PLACEMENTS) {
        assertThatThrownBy(
                () -> imports.process(PLACEMENTS, "t.csv", csv(template.exampleCsv()), PREVIEW, ""))
            .hasMessageContaining("active Module");
        setup.activateAcademicModule(lookup.byCode(AcademicModule.class, "bio101"), 0);
      }
      UUID scopeId =
          switch (dataset) {
            case MODULES, PROGRAMMES -> lookup.byCode(AcademicUnit.class, "BIO");
            case VERSIONS -> lookup.byCode(Programme.class, "BSBIO");
            case PLACEMENTS -> lookup.draftVersion("BSBIO", "2027.1");
            default -> null;
          };
      assertThat(importFile(dataset, bytes, scopeId).rowCount()).isEqualTo(manual.size());
    }
    assertThat(count("academic_units")).isEqualTo(2);
    assertThat(count("academic_units_aud")).isEqualTo(2);
    assertThat(count("curriculum_modules")).isOne();
    UUID moduleId = lookup.byCode(AcademicModule.class, "BIO101");
    UUID programmeId = lookup.byCode(Programme.class, "BSBIO");
    assertThat(setup.moduleDetail(moduleId).code()).isEqualTo("BIO101");
    assertThat(setup.programmeDetail(programmeId).code()).isEqualTo("BSBIO");
    assertThat(setup.moduleAudit(moduleId).entries())
        .extracting(RecordAuditView.Entry::action)
        .containsExactly("Module updated", "Module created");
    assertThat(setup.moduleAudit(moduleId).entries().getFirst().changes())
        .contains(new RecordAuditView.Change("Status", "DRAFT", "ACTIVE"));
    assertThat(setup.programmeAudit(programmeId).entries())
        .extracting(RecordAuditView.Entry::action)
        .containsExactly("Programme created");
    assertThat(db.queryForObject("select status from programmes where code='BSBIO'", String.class))
        .isEqualTo("DRAFT");
    assertThatThrownBy(
            () -> imports.process(UNITS, "same.csv", csv(UNITS.template.exampleCsv()), PREVIEW, ""))
        .hasMessageContaining("Row 2")
        .hasMessageContaining("already exists");
    UUID facultyId = lookup.byCode(AcademicUnit.class, "SCI");
    assertThatThrownBy(
            () ->
                imports.process(
                    MODULES, "t.csv", csv(MODULES.template.exampleCsv()), PREVIEW, "", facultyId))
        .hasMessageContaining("Row 2")
        .hasMessageContaining("ownerCode");
    assertThatThrownBy(() -> lookup.draftVersion("BSBIO", "missing"))
        .hasMessageContaining("No draft");
  }

  @Test
  void previewLeavesNoAuditAndAnyBadRowRollsBackEarlierRows() {
    String header = String.join(",", PROGRAMME_TYPES.template.columns()) + "\n";
    String clean = header + "SPECIAL,An example\n";
    var before = count("programme_types");
    var audited = count("programme_types_aud");
    var preview = imports.process(PROGRAMME_TYPES, "special.csv", csv(clean), PREVIEW, "");
    assertThat(preview.sample()).hasSize(1);
    assertThat(count("programme_types")).isEqualTo(before);
    assertThat(count("programme_types_aud")).isEqualTo(audited);
    assertThatThrownBy(
            () ->
                imports.process(
                    PROGRAMME_TYPES,
                    "special.csv",
                    csv(clean + "THIRD,Changed file\n"),
                    APPLY,
                    preview.digest()))
        .hasMessageContaining("Preview");
    assertThatThrownBy(
            () ->
                imports.process(
                    PROGRAMME_TYPES, "bad.csv", csv(clean + "SPECIAL,Repeated\n"), PREVIEW, ""))
        .hasMessageContaining("Row 3");
    assertThatThrownBy(
            () -> imports.process(PROGRAMME_TYPES, "bad.csv", csv(header + "B@D,\n"), PREVIEW, ""))
        .hasMessageContaining("Row 2")
        .hasMessageContaining("name");
    assertThatThrownBy(
            () ->
                imports.process(
                    MODULES,
                    "bad.csv",
                    csv(MODULES.template.exampleCsv().replace(",BIO,", ",MISSING,")),
                    PREVIEW,
                    ""))
        .hasMessageContaining("Unknown AcademicUnit code");
    assertThat(count("programme_types")).isEqualTo(before);
    assertThat(count("programme_types_aud")).isEqualTo(audited);
  }

  @Test
  void applyRollsBackEarlierRowsWhenAConcurrentImportClaimsACodeAfterPreview() {
    String header = String.join(",", PROGRAMME_TYPES.template.columns()) + "\n";
    byte[] winner = csv(header + "RACEWIN,Existing type\n");
    byte[] batch = csv(header + "RACEFIRST,Earlier row\nRACEWIN,Later row\n");
    var preview = imports.process(PROGRAMME_TYPES, "batch.csv", batch, PREVIEW, "");
    var single = imports.process(PROGRAMME_TYPES, "winner.csv", winner, PREVIEW, "");
    imports.process(PROGRAMME_TYPES, "winner.csv", winner, APPLY, single.digest());
    int saved = count("programme_types");
    int audited = count("programme_types_aud");
    assertThatThrownBy(
            () -> imports.process(PROGRAMME_TYPES, "batch.csv", batch, APPLY, preview.digest()))
        .hasMessageContaining("Row 3");
    assertThat(count("programme_types")).isEqualTo(saved);
    assertThat(count("programme_types_aud")).isEqualTo(audited);
    assertThat(
            db.queryForObject(
                "select count(*) from programme_types where code='RACEFIRST'", Integer.class))
        .isZero();
  }

  @Test
  void staffCannotImportAnotherDatasetWithOnlyModulePermission() {
    SecurityContextHolder.getContext()
        .setAuthentication(
            new UsernamePasswordAuthenticationToken(
                "limited",
                "",
                List.of(new SimpleGrantedAuthority("PERM_ACADEMIC_SETUP_MODULE_CREATE"))));
    try {
      assertThat(controller.templates()).hasSize(8);
      var file = new MockMultipartFile("file", new byte[0]);
      assertThatThrownBy(() -> controller.programmes(file, PREVIEW, "", null))
          .isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
      assertThatThrownBy(
              () ->
                  controller.modules(
                      new MockMultipartFile("file", new byte[512 * 1024 + 1]), PREVIEW, "", null))
          .hasMessageContaining("512 KiB");
    } finally {
      SecurityContextHolder.clearContext();
    }
  }
}
