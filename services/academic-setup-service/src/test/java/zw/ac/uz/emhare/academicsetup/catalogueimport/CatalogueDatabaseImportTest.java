package zw.ac.uz.emhare.academicsetup.catalogueimport;

import static org.assertj.core.api.Assertions.*;
import static zw.ac.uz.emhare.academicsetup.catalogueimport.CatalogueDataset.*;
import static zw.ac.uz.emhare.academicsetup.catalogueimport.CatalogueImportService.Mode.*;

import java.io.IOException;
import java.math.BigDecimal;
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
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.server.ResponseStatusException;
import org.testcontainers.junit.jupiter.*;
import org.testcontainers.postgresql.PostgreSQLContainer;
import zw.ac.uz.emhare.academicsetup.api.controller.AcademicRegisterController;
import zw.ac.uz.emhare.academicsetup.api.controller.AcademicSetupController;
import zw.ac.uz.emhare.academicsetup.api.controller.CatalogueImportController;
import zw.ac.uz.emhare.academicsetup.api.controller.CompactRegisterController;
import zw.ac.uz.emhare.academicsetup.api.model.AcademicSetupRequests.AddCurriculumModule;
import zw.ac.uz.emhare.academicsetup.api.model.AcademicSetupRequests.CreateAcademicModule;
import zw.ac.uz.emhare.academicsetup.api.model.AcademicSetupRequests.CreateAcademicUnit;
import zw.ac.uz.emhare.academicsetup.api.model.AcademicSetupRequests.CreateAcademicUnitType;
import zw.ac.uz.emhare.academicsetup.api.model.AcademicSetupRequests.CreateAcademicYear;
import zw.ac.uz.emhare.academicsetup.api.model.AcademicSetupRequests.CreateIntake;
import zw.ac.uz.emhare.academicsetup.api.model.AcademicSetupRequests.CreateProgramme;
import zw.ac.uz.emhare.academicsetup.api.model.AcademicSetupRequests.CreateProgrammeLevel;
import zw.ac.uz.emhare.academicsetup.api.model.AcademicSetupRequests.CreateProgrammeType;
import zw.ac.uz.emhare.academicsetup.api.model.AcademicSetupRequests.CreateProgrammeVersion;
import zw.ac.uz.emhare.academicsetup.api.model.AcademicSetupRequests.UpdateAcademicUnit;
import zw.ac.uz.emhare.academicsetup.api.model.AcademicSetupRequests.UpdateAcademicYear;
import zw.ac.uz.emhare.academicsetup.api.model.AcademicSetupRequests.UpdateProgramme;
import zw.ac.uz.emhare.academicsetup.api.model.IntakeProgrammePageRequest;
import zw.ac.uz.emhare.academicsetup.application.AcademicSetupService;
import zw.ac.uz.emhare.academicsetup.application.OpenIntakeLookup;
import zw.ac.uz.emhare.academicsetup.domain.model.*;
import zw.ac.uz.emhare.academicsetup.domain.model.AcademicModule;
import zw.ac.uz.emhare.academicsetup.domain.model.AcademicUnit;
import zw.ac.uz.emhare.academicsetup.domain.model.CurriculumModuleType;
import zw.ac.uz.emhare.academicsetup.domain.model.Programme;
import zw.ac.uz.emhare.academicsetup.infrastructure.persistence.AcademicUnitTypeRepository;
import zw.ac.uz.emhare.academicsetup.infrastructure.persistence.CatalogueCodeLookup;
import zw.ac.uz.emhare.academicsetup.infrastructure.persistence.ProgrammeLevelRepository;
import zw.ac.uz.emhare.common.admissions.ProgrammeOfferDates;
import zw.ac.uz.emhare.common.persistence.RecordAuditView;

/**
 * Uses the deployed Flyway schema and the actual service, permission interceptor and
 * Envers. @author Tinashe K
 */
@org.junit.jupiter.api.TestMethodOrder(org.junit.jupiter.api.MethodOrderer.OrderAnnotation.class)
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

  @org.springframework.test.context.bean.override.mockito.MockitoBean
  zw.ac.uz.emhare.academicsetup.integration.AcademicUnitUsageClient usage;

  @Autowired CatalogueImportService imports;
  @Autowired CatalogueImportController controller;
  @Autowired JdbcTemplate db;
  @Autowired AcademicSetupService setup;
  @Autowired AcademicRegisterController pages;
  @Autowired AcademicUnitTypeRepository unitTypes;
  @Autowired ProgrammeLevelRepository levelsRepository;
  @Autowired AcademicSetupController academic;
  @Autowired jakarta.persistence.EntityManager manager;

  @Test
  @org.springframework.transaction.annotation.Transactional
  void openIntakesUseActiveProgrammesBeforeCurriculumApprovalAndScopeOfferExceptions() {
    var actor = UUID.randomUUID();
    var jwt =
        Jwt.withTokenValue("test-token").header("alg", "none").subject(actor.toString()).build();
    SecurityContextHolder.getContext()
        .setAuthentication(
            new JwtAuthenticationToken(
                jwt, List.of(new SimpleGrantedAuthority("PERM_ACADEMIC_SETUP_UNIT_UPDATE"))));
    try {
      var now = LocalDate.now();
      var year = new AcademicYear("Registration test", now.minusMonths(3), now.plusMonths(3));
      var types = unitTypes.findAllByOrderByLevelOrderAsc();
      if (types.isEmpty()) {
        var facultyType = new AcademicUnitType("RGF", "Faculty", 1, false);
        var departmentType = new AcademicUnitType("RGT", "Department", 2, true);
        manager.persist(facultyType);
        manager.persist(departmentType);
        types = List.of(facultyType, departmentType);
      }
      AcademicUnit department = null;
      for (var type : types) {
        department =
            new AcademicUnit(
                type,
                department,
                "REG" + type.getLevelOrder(),
                "Registry " + type.getLevelOrder(),
                null,
                null);
        manager.persist(department);
        if (type.isLeafAllowed()) break;
      }
      var route = new ProgrammeType("RGT", "Registry");
      var level = new ProgrammeLevel("RGT", "Registry", 91);
      var programme =
          new Programme(department, route, level, "RGT", "Registry", "Degree", 6, 8, null);
      var version = new ProgrammeVersion(programme, "RG1", now.minusMonths(3), null);
      var intake = new Intake(year, "RGT", "Registry", now.minusDays(1), now.plusDays(1));
      for (Object row :
          List.of(
              year, route, level, programme, intake, new IntakeProgrammeLevelTarget(intake, level)))
        manager.persist(row);
      manager.flush();
      year.open(year.getVersion());
      intake.open(intake.getVersion());
      var selection =
          new OpenIntakeLookup.Selection(
              List.of(programme.getId()),
              Map.of("ids", intake.getId().toString(), "search", "Regist", "size", "1"));
      assertThat(pages.startIntakes(selection).items()).isEmpty();
      assertThat(pages.openProgrammeIds(0)).doesNotContain(programme.getId());
      var offeredIn = Map.of("offeredIn", intake.getId().toString());
      assertThat(pages.lookup("programmes", offeredIn).items()).isEmpty();

      programme.activate(programme.getVersion());
      manager.flush();
      assertThat(pages.startIntakes(selection).items().getFirst().id()).isEqualTo(intake.getId());
      var excluded =
          new OpenIntakeLookup.Selection(
              List.of(programme.getId()), Map.of("excludeIds", intake.getId().toString()));
      assertThat(pages.startIntakes(excluded).totalElements()).isZero();
      assertThat(pages.openProgrammeIds(0)).contains(programme.getId());
      assertThat(pages.lookup("programmes", offeredIn).items()).hasSize(1);

      manager.persist(version);
      manager.flush();
      assertThat(pages.startIntakes(selection).items().getFirst().id()).isEqualTo(intake.getId());
      version.approve(UUID.randomUUID(), java.time.Instant.now(), version.getVersion());
      manager.flush();
      assertThat(pages.startIntakes(selection).items().getFirst().id()).isEqualTo(intake.getId());
      assertThat(pages.openProgrammeIds(0)).contains(programme.getId());
      var empty = java.util.Set.<UUID>of();
      assertThat(department.getParent()).isNotNull();
      var direct = java.util.Set.of(programme.getId());
      for (var rule :
          List.of(
              new OpenIntakeLookup.RouteSelection(
                  java.util.Set.of(level.getId()), empty, empty, empty, empty),
              new OpenIntakeLookup.RouteSelection(
                  empty, java.util.Set.of(route.getId()), empty, empty, empty),
              new OpenIntakeLookup.RouteSelection(
                  empty, empty, java.util.Set.of(department.getId()), empty, empty),
              new OpenIntakeLookup.RouteSelection(
                  empty, empty, java.util.Set.of(department.getParent().getId()), empty, empty),
              new OpenIntakeLookup.RouteSelection(empty, empty, empty, direct, empty))) {
        var matched = pages.routeProgrammes(rule);
        assertThat(matched.programmeIds()).containsExactly(programme.getId());
        assertThat(matched.programmeLevelIds()).containsExactly(level.getId());
      }
      assertThat(
              pages
                  .routeProgrammes(
                      new OpenIntakeLookup.RouteSelection(
                          java.util.Set.of(level.getId()), empty, empty, direct, direct))
                  .programmeIds())
          .isEmpty();
      assertThat(pages.lookup("programmes", Map.of("offeredIn", intake.getId().toString())).items())
          .hasSize(1);
      assertThat(
              pages
                  .lookup(
                      "intakes",
                      Map.of("openForApplications", "false", "ids", intake.getId().toString()))
                  .items())
          .hasSize(1);
      assertThat(pages.offerDates(intake.getId(), null).exception()).isNull();
      manager.persist(
          new IntakeProgrammeOfferDates(
              intake.getId(),
              new ProgrammeOfferDates(programme.getId(), now, null, null, null),
              "Authorised change of date"));
      manager.flush();
      assertThat(pages.offerDates(intake.getId(), programme.getId()).exception().registrationDate())
          .isEqualTo(now);
      assertThatThrownBy(() -> pages.offerDates(UUID.randomUUID(), null))
          .isInstanceOf(IllegalArgumentException.class);
      assertThat(academic.overview().activeProgrammes()).isPositive();
    } finally {
      SecurityContextHolder.clearContext();
    }
  }

  @Autowired jakarta.persistence.EntityManagerFactory factory;

  @Test
  void overviewUsesOneDatabaseRoundTripWithoutHydratingEntities() {
    var statistics = factory.unwrap(org.hibernate.SessionFactory.class).getStatistics();
    boolean previous = statistics.isStatisticsEnabled();
    statistics.setStatisticsEnabled(true);
    try {
      long statements = statistics.getPrepareStatementCount();
      long entities = statistics.getEntityLoadCount();
      setup.overview();
      assertThat(statistics.getPrepareStatementCount() - statements).isEqualTo(1);
      assertThat(statistics.getEntityLoadCount()).isEqualTo(entities);
    } finally {
      statistics.setStatisticsEnabled(previous);
    }
  }

  @Autowired CompactRegisterController register;
  @Autowired CatalogueCodeLookup lookup;

  @Test
  void previewsAndSoftDeletesAnEntireAcademicBranchWithAudit() {
    var actor = UUID.randomUUID();
    var jwt =
        Jwt.withTokenValue("test-token").header("alg", "none").subject(actor.toString()).build();
    var permissionCodes =
        List.of(
            "ACADEMIC_SETUP_UNIT_UPDATE",
            "ACADEMIC_REGISTRATION_RULE_READ",
            "ACADEMIC_SETUP_UNIT_DELETE",
            "ACADEMIC_SETUP_PROGRAMME_READ",
            "ACADEMIC_SETUP_MODULE_READ",
            "ACADEMIC_SETUP_CURRICULUM_MODULE_USAGE_READ");
    SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));
    try {
      var types = unitTypes.findAllByOrderByLevelOrderAsc();
      var rootType =
          types.stream()
              .filter(type -> type.getLevelOrder() == 1)
              .findFirst()
              .map(type -> type.getId())
              .orElseGet(
                  () ->
                      setup
                          .createAcademicUnitType(
                              new CreateAcademicUnitType("CASCADE_FAC", "Faculty", 1, false))
                          .id());
      var leafType =
          types.stream()
              .filter(type -> type.getLevelOrder() == 2 && type.isLeafAllowed())
              .findFirst()
              .map(type -> type.getId())
              .orElseGet(
                  () ->
                      setup
                          .createAcademicUnitType(
                              new CreateAcademicUnitType("CASCADE_DEPT", "Department", 2, true))
                          .id());
      var root =
          setup.createAcademicUnit(
              new CreateAcademicUnit(rootType, null, "CASCADE_FAC", "Cascade faculty", null, null));
      var child =
          setup.createAcademicUnit(
              new CreateAcademicUnit(
                  leafType, root.id(), "CASCADE_DEPT", "Cascade department", null, null));
      var unaffected =
          setup.createAcademicUnit(
              new CreateAcademicUnit(
                  rootType, null, "CASCADE_KEEP", "Unaffected faculty", null, null));
      var linked =
          setup.createAcademicUnit(
              new CreateAcademicUnit(leafType, unaffected.id(), "LINKED", "Linked", null, null));
      var programmeLevel =
          levelsRepository.findAllByOrderBySortOrderAsc().stream()
              .findFirst()
              .map(level -> level.getId())
              .orElseGet(
                  () ->
                      setup
                          .createProgrammeLevel(
                              new CreateProgrammeLevel("CASCADE_LEVEL", "Cascade level", 1))
                          .id());
      var programmeType =
          setup.createProgrammeType(new CreateProgrammeType("CASCADE_TYPE", "Cascade degree"));
      var programme =
          setup.createProgramme(
              new CreateProgramme(
                  child.id(),
                  programmeType.id(),
                  programmeLevel,
                  "CAS1",
                  "Cascade programme",
                  "Degree",
                  6,
                  8,
                  null));
      assertThatThrownBy(() -> academic.previewAcademicUnitDeletion(root.id()))
          .isInstanceOf(AccessDeniedException.class);
      SecurityContextHolder.getContext()
          .setAuthentication(
              new JwtAuthenticationToken(
                  jwt,
                  permissionCodes.stream()
                      .map(code -> new SimpleGrantedAuthority("PERM_" + code))
                      .toList()));

      var preview = academic.previewAcademicUnitDeletion(root.id());
      assertThat(preview.childUnits()).isEqualTo(1);
      assertThat(preview.programmes()).isEqualTo(1);
      assertThat(preview.modules()).isZero();
      var module =
          setup.createAcademicModule(
              new CreateAcademicModule(
                  child.id(), "CAS101", "Cascade Module", "Test module", BigDecimal.TEN, 1, null));
      setup.activateAcademicModule(module.id(), module.version());
      var version =
          setup.createProgrammeVersion(
              programme.id(),
              new CreateProgrammeVersion("CASCADE_V1", LocalDate.of(2199, 1, 1), null));
      var placement =
          setup.addCurriculumModule(
              version.id(),
              new AddCurriculumModule(
                  module.id(), 1, CurriculumModuleType.COMPULSORY, BigDecimal.TEN, null, 1, null));
      var summary = academic.overview();
      assertThat(summary.activeUnits()).isGreaterThanOrEqualTo(4);
      assertThat(summary.activeModules()).isPositive();
      assertThat(summary.unitCounts()).isNotEmpty();
      assertThat(summary.inactiveCatalogueRecords()).isPositive();
      assertThat(summary.programmeStatusCounts()).containsKey("DRAFT");
      var eligible =
          pages.startIntakes(
              new zw.ac.uz.emhare.academicsetup.application.OpenIntakeLookup.Selection(
                  List.of(programme.id()), Map.of("size", "1", "search", "no such intake")));
      assertThat(eligible.totalElements()).isZero();
      assertThat(
              pages
                  .lookup(
                      "intakes",
                      Map.of(
                          "openForApplications",
                          "true",
                          "excludeId",
                          UUID.randomUUID().toString(),
                          "size",
                          "1"))
                  .items()
                  .size())
          .isLessThanOrEqualTo(1);
      assertThat(
              pages.lookup("programmes", Map.of("offeredIn", UUID.randomUUID().toString())).items())
          .isEmpty();
      assertThat(pages.openProgrammeIds(0)).doesNotContain(programme.id());
      var branchIds =
          String.join(
              ",",
              root.id().toString(),
              child.id().toString(),
              unaffected.id().toString(),
              linked.id().toString());
      var orderedUnits = List.of(root.id(), child.id(), unaffected.id(), linked.id());
      for (int index = 0; index < orderedUnits.size(); index++) {
        var branchPage =
            pages.register(
                "academicUnits",
                Map.of("ids", branchIds, "size", "1", "page", String.valueOf(index)));
        assertThat(branchPage.totalElements()).isEqualTo(4);
        assertThat(branchPage.items().getFirst().get("id")).isEqualTo(orderedUnits.get(index));
      }
      assertThat(
              pages
                  .register("academicUnits", Map.of("ids", branchIds, "sort", "name"))
                  .items()
                  .getFirst())
          .containsEntry("id", child.id());
      var units =
          pages.register(
              "academicUnits",
              Map.of(
                  "size",
                  "1",
                  "page",
                  "1",
                  "search",
                  "cascade_",
                  "filter.name",
                  "faculty",
                  "sort",
                  "code",
                  "direction",
                  "desc"));
      assertThat(units.totalElements()).isEqualTo(2);
      assertThat(units.items())
          .singleElement()
          .satisfies(row -> assertThat(row).containsEntry("id", root.id()));
      assertThat(
              pages
                  .register(
                      "academicUnits", Map.of("size", "1", "page", "99", "search", "cascade_"))
                  .items())
          .isEmpty();
      assertThat(
              pages
                  .lookup(
                      "academicUnits",
                      Map.of("parentId", root.id().toString(), "eligibleOwner", "true"))
                  .items())
          .singleElement()
          .satisfies(
              row -> assertThat(row).containsEntry("id", child.id()).doesNotContainKey("version"));
      assertThat(
              pages
                  .lookup(
                      "academicUnits",
                      Map.of(
                          "levelOrder",
                          "2",
                          "eligibleParent",
                          "true",
                          "excludeId",
                          root.id().toString()))
                  .items())
          .extracting(row -> row.get("id"))
          .contains(unaffected.id())
          .doesNotContain(root.id());
      assertThat(pages.register("academicUnitTypes", Map.of("levelOrder", "2")).totalElements())
          .isOne();
      assertThat(
              pages
                  .lookup(
                      "programmes",
                      Map.of(
                          "programmeLevelIds",
                          programmeLevel.toString(),
                          "ownerId",
                          child.id().toString(),
                          "status",
                          "DRAFT",
                          "search",
                          "CAS1"))
                  .items())
          .singleElement()
          .satisfies(
              row ->
                  assertThat(row)
                      .containsEntry("programmeLevelId", programmeLevel)
                      .doesNotContainKey("changeReason"));
      assertThat(
              pages
                  .register("modules", Map.of("ids", module.id() + "," + UUID.randomUUID()))
                  .items())
          .singleElement()
          .satisfies(row -> assertThat(row).containsEntry("owningAcademicUnitName", child.name()));
      assertThat(
              pages
                  .lookup(
                      "modules",
                      Map.of(
                          "availableForVersionId",
                          version.id().toString(),
                          "id",
                          module.id().toString()))
                  .items())
          .isEmpty();
      var allocations =
          pages.register(
              "curriculumModules",
              Map.of("programmeVersionId", version.id().toString(), "filter.moduleCode", "cas1"));
      assertThat(allocations.totalAllocations()).isOne();
      assertThat(allocations.totalCredits()).isEqualByComparingTo("10");
      assertThat(allocations.items())
          .singleElement()
          .satisfies(row -> assertThat(row).containsEntry("moduleId", module.id()));
      for (String resource :
          List.of(
              "academicUnitTypes",
              "academicUnits",
              "academicYears",
              "academicPeriods",
              "academicPeriodTypes",
              "intakes",
              "programmeLevels",
              "programmeTypes",
              "programmes",
              "modules")) {
        pages.register(resource, Map.of("search", "%"));
        pages.lookup(resource, Map.of("search", "%"));
      }
      var curricula =
          pages.register(
              "programmeVersions",
              Map.of("search", "Cascade programme", "sort", "programmeCode", "size", "25"));
      assertThat(curricula.totalElements()).isOne();
      assertThat(curricula.items())
          .singleElement()
          .satisfies(
              row ->
                  assertThat(row)
                      .containsEntry("programmeCode", "CAS1")
                      .containsEntry("programmeName", "Cascade programme")
                      .containsEntry("versionCode", "CASCADE_V1")
                      .containsEntry("curriculumModuleCount", 1L));
      assertThat(
              pages
                  .register(
                      "programmeVersions",
                      Map.of("filter.programmeCode", "CAS1", "size", "1", "page", "1"))
                  .items())
          .isEmpty();
      assertThatThrownBy(() -> pages.lookup("programmeVersions", Map.of()))
          .isInstanceOf(IllegalArgumentException.class);
      assertThatThrownBy(() -> pages.register("programmeVersions", Map.of("versionTab", "draft")))
          .isInstanceOf(IllegalArgumentException.class);
      assertThat(
              pages
                  .register("programmeVersions", Map.of("programmeId", programme.id().toString()))
                  .items())
          .singleElement()
          .satisfies(row -> assertThat(row).containsEntry("curriculumModuleCount", 1L));
      assertThat(
              pages
                  .register("academicUnits", Map.of("id", child.id().toString()))
                  .items()
                  .getFirst())
          .containsEntry("parentName", root.name());
      assertThat(
              pages
                  .lookup(
                      "academicUnitTypes",
                      Map.of(
                          "leafAllowed",
                          "true",
                          "codes",
                          "a,"
                              + types.stream()
                                  .filter(type -> type.getId().equals(leafType))
                                  .map(type -> type.getCode())
                                  .findFirst()
                                  .orElse("CASCADE_DEPT")))
                  .totalElements())
          .isOne();
      assertThat(
              pages
                  .lookup(
                      "programmes", Map.of("excludeIds", programme.id().toString(), "code", "cas1"))
                  .items())
          .isEmpty();
      for (String tab : List.of("active", "draft", "inactive")) {
        assertThat(
                pages
                    .register(
                        "programmeVersions",
                        Map.of(
                            "programmeId",
                            programme.id().toString(),
                            "versionTab",
                            tab,
                            "sort",
                            "curriculumModuleCount"))
                    .totalElements())
            .isEqualTo(tab.equals("draft") ? 1 : 0);
      }
      assertThat(
              pages
                  .register(
                      "curriculumModules",
                      Map.of("programmeVersionId", version.id().toString(), "deleted", "true"))
                  .totalAllocations())
          .isZero();
      assertThat(
              pages
                  .register(
                      "programmes", Map.of("filter.minimumDurationPeriods", "3", "code", "CAS1"))
                  .totalElements())
          .isOne();
      var start = LocalDate.of(2203, 1, 1);
      var year =
          setup.createAcademicYear(new CreateAcademicYear("2203", start, start.plusMonths(11)));
      var intake =
          setup.createIntake(
              new CreateIntake(
                  year.id(),
                  "CASCADE_A",
                  "Early intake",
                  start,
                  start.plusDays(31),
                  List.of(programmeLevel),
                  List.of()));
      var listRow =
          pages
              .register(
                  "intakes",
                  Map.of(
                      "academicYearId",
                      year.id().toString(),
                      "filter.eligibility",
                      "all active",
                      "sort",
                      "eligibility"))
              .items()
              .getFirst();
      assertThat(listRow)
          .containsEntry("programmeLevelCount", 1L)
          .containsEntry("programmeLevels", List.of());
      var detailRow =
          pages.register("intakes", Map.of("id", intake.id().toString())).items().getFirst();
      assertThat(detailRow)
          .containsEntry("programmeLevels", intake.programmeLevels())
          .containsEntry("allProgrammesInSelectedLevels", true);
      pages.register("academicPeriods", Map.of("recommended", "true", "excludeStatus", "ARCHIVED"));
      assertThat(
              pages
                  .register("academicUnits", Map.of("id", root.id().toString()))
                  .items()
                  .getFirst())
          .containsEntry("childTypeId", leafType)
          .containsEntry("hasChildren", true)
          .containsEntry("eligibleParent", true)
          .containsEntry("eligibleOwner", false);
      assertThat(
              pages
                  .register("academicUnits", Map.of("id", child.id().toString()))
                  .items()
                  .getFirst())
          .containsEntry("eligibleOwner", true)
          .containsEntry("eligibleParent", false);
      assertThat(
              pages
                  .intakeProgrammes(
                      new IntakeProgrammePageRequest(
                          List.of(programmeLevel), List.of(programme.id()), 0, 25, "CAS1"))
                  .totalElements())
          .isZero();
      assertThat(
              pages
                  .intakeProgrammes(
                      new IntakeProgrammePageRequest(List.of(programmeLevel), List.of(), 0, 25, ""))
                  .totalElements())
          .isNotNegative();
      var periodId = UUID.randomUUID().toString();
      var versionId = version.id().toString();
      assertThat(
              pages
                  .register(
                      "registrationRequirements",
                      Map.of("programmeVersionId", versionId, "search", "CAS"))
                  .items())
          .isEmpty();
      assertThat(
              pages
                  .register(
                      "registrationOfferings",
                      Map.of(
                          "programmeVersionId",
                          versionId,
                          "academicPeriodId",
                          periodId,
                          "search",
                          "CAS"))
                  .items())
          .isEmpty();
      assertThat(
              pages
                  .register(
                      "curriculumModules",
                      Map.of(
                          "programmeVersionId",
                          versionId,
                          "periodNumber",
                          "1",
                          "registrationPeriodId",
                          periodId))
                  .items())
          .isEmpty();
      assertThatThrownBy(
              () ->
                  pages.register(
                      "curriculumModules",
                      Map.of("programmeVersionId", versionId, "periodNumber", "0")))
          .isInstanceOf(IllegalArgumentException.class);
      var deletionOperator = SecurityContextHolder.getContext().getAuthentication();
      var checker =
          Jwt.withTokenValue("test-checker")
              .header("alg", "none")
              .subject(UUID.randomUUID().toString())
              .build();
      SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(checker));
      setup.approveProgrammeVersion(version.id(), version.version());
      SecurityContextHolder.getContext().setAuthentication(deletionOperator);
      assertThatThrownBy(() -> academic.deleteAcademicUnit(root.id(), preview.revision()))
          .isInstanceOf(IllegalStateException.class)
          .hasMessageContaining("changed");
      var updatedPreview = academic.previewAcademicUnitDeletion(root.id());
      assertThat(updatedPreview.modules()).isEqualTo(1);
      assertThat(
              academic
                  .deleteAcademicUnit(root.id(), updatedPreview.revision())
                  .getStatusCode()
                  .value())
          .isEqualTo(204);

      assertThat(
              pages
                  .register("academicUnits", Map.of("deleted", "true", "id", child.id().toString()))
                  .items()
                  .getFirst())
          .containsEntry("deleted", true)
          .containsEntry("eligibleOwner", false)
          .containsEntry("eligibleParent", false);
      assertThat(academic.overview().activeUnits()).isEqualTo(summary.activeUnits() - 2);
      assertThat(pages.register("academicUnits", Map.of("search", "CASCADE_")).items())
          .extracting(row -> row.get("id"))
          .contains(unaffected.id())
          .doesNotContain(root.id(), child.id());
      for (String resource : List.of("programmes", "modules", "academicUnits")) {
        var ownerScope = resource.equals("academicUnits") ? "parentId" : "ownerId";
        var owner = resource.equals("academicUnits") ? root.id() : child.id();
        assertThat(pages.register(resource, Map.of(ownerScope, owner.toString())).items())
            .isEmpty();
        assertThat(
                pages
                    .register(resource, Map.of(ownerScope, owner.toString(), "deleted", "true"))
                    .totalElements())
            .isOne();
      }
      assertThat(pages.register("academicUnits", Map.of("deleted", "true")).items())
          .extracting(row -> row.get("id"))
          .contains(root.id(), child.id());
      assertThat(pages.register("programmes", Map.of("deleted", "true")).items())
          .extracting(row -> row.get("id"))
          .contains(programme.id());
      assertThat(pages.register("modules", Map.of("deleted", "true")).items())
          .extracting(row -> row.get("id"))
          .contains(module.id());
      assertThat(academic.deletedCurriculumModules(version.id())).isEmpty();
      assertThat(
              register
                  .readCurriculumModules("curriculum-modules", placement.id(), false, false)
                  .details()
                  .deleted())
          .isFalse();
      assertThatThrownBy(() -> academic.previewAcademicUnitDeletion(root.id()))
          .isInstanceOf(IllegalArgumentException.class);
      assertThatThrownBy(() -> setup.programmeDetail(programme.id()))
          .isInstanceOf(IllegalArgumentException.class);
      assertThatThrownBy(() -> setup.moduleDetail(module.id()))
          .isInstanceOf(IllegalArgumentException.class);
      assertThatThrownBy(() -> setup.programmeVersions(programme.id()))
          .isInstanceOf(IllegalArgumentException.class);
      assertThatThrownBy(
              () ->
                  setup.updateAcademicUnit(
                      root.id(), new UpdateAcademicUnit("Changed", null, null, 0L)))
          .isInstanceOf(IllegalArgumentException.class);
      assertThatThrownBy(() -> setup.approveProgrammeVersion(version.id(), 0))
          .isInstanceOf(IllegalArgumentException.class);
      assertThatThrownBy(
              () -> register.readAcademicUnits("academic-units", root.id(), false, false))
          .isInstanceOf(ResponseStatusException.class);
      var record = register.readAcademicUnits("academic-units", root.id(), true, true);
      assertThat(record.details().deleted()).isTrue();
      assertThat(record.audit().entries().getFirst().action()).isEqualTo("Academic unit deleted");
      assertThat(record.audit().entries().getFirst().actor()).isEqualTo(actor);
      assertThat(register.readProgramme(programme.id(), false, true).details().deleted()).isTrue();
      assertThat(register.readModule(module.id(), false, true).details().deleted()).isTrue();
      assertThat(setup.curriculum(version.id()))
          .extracting(value -> value.id())
          .containsExactly(placement.id());
      assertThat(
              db.queryForObject(
                  "select status from programme_versions where id = ?", String.class, version.id()))
          .isEqualTo("APPROVED");
      assertThatThrownBy(() -> academic.purgeAcademicUnit(root.id(), 1, "Bearer test"))
          .hasMessageContaining("related");
      assertThatThrownBy(() -> academic.purgeAcademicUnit(child.id(), 1, "Bearer test"))
          .hasMessageContaining("related");
      assertThatThrownBy(() -> academic.restoreAcademicUnit(child.id(), 1))
          .hasMessageContaining("parent");
      assertThatThrownBy(() -> academic.restoreAcademicUnit(root.id(), 0))
          .hasMessageContaining("changed");
      var moved =
          academic.editDeletedAcademicUnit(
              child.id(), new UpdateAcademicUnit("Moved", null, null, 1, unaffected.id()));
      assertThat(moved.parentId()).isEqualTo(unaffected.id());
      assertThat(pages.register("academicUnits", Map.of("deleted", "true")).items())
          .extracting(row -> row.get("id"))
          .contains(child.id());
      academic.restoreAcademicUnit(child.id(), moved.version());
      academic.restoreAcademicUnit(root.id(), 1);
      var history =
          register.readAcademicUnits("academic-units", child.id(), true, false).audit().entries();
      assertThat(history.getFirst().action()).isEqualTo("Academic unit restored");
      assertThat(history.get(1).changes())
          .contains(new RecordAuditView.Change("Parent code", root.code(), unaffected.code()));
      assertThat(pages.register("academicUnits", Map.of()).items())
          .extracting(row -> row.get("id"))
          .contains(child.id(), root.id());
      assertThat(pages.register("modules", Map.of("deleted", "true")).items())
          .extracting(row -> row.get("id"))
          .contains(module.id());
      assertThatThrownBy(() -> academic.purgeAcademicUnit(root.id(), 2, "Bearer test"))
          .hasMessageContaining("Deleted");
      assertThatThrownBy(
              () ->
                  academic.updateAcademicUnit(
                      child.id(),
                      new UpdateAcademicUnit(
                          "Moved",
                          null,
                          null,
                          moved.version() + 1,
                          root.id(),
                          null,
                          root.code().toLowerCase(java.util.Locale.ROOT))))
          .hasMessageContaining("Academic unit code already exists");
      var current =
          academic.updateAcademicUnit(
              child.id(),
              new UpdateAcademicUnit(
                  "Moved", null, null, moved.version() + 1, root.id(), null, "faefs"));
      assertThat(current.code()).isEqualTo("FAEFS");
      assertThat(
              db.queryForObject(
                  "select code from academic_units where id = ?", String.class, child.id()))
          .isEqualTo("FAEFS");
      assertThat(current.parentId()).isEqualTo(root.id());
      assertThatThrownBy(
              () ->
                  academic.updateAcademicUnit(
                      root.id(), new UpdateAcademicUnit("Invalid", null, null, 2, child.id())))
          .hasMessageContaining("immediately");
      academic.deleteAcademicUnit(
          unaffected.id(), academic.previewAcademicUnitDeletion(unaffected.id()).revision());
      assertThatThrownBy(() -> academic.purgeAcademicUnit(unaffected.id(), 0, "Bearer test"))
          .hasMessageContaining("changed");
      assertThatThrownBy(() -> academic.purgeAcademicUnit(linked.id(), 1, "Bearer test"))
          .hasMessageContaining("parent");
      academic.editDeletedAcademicUnit(
          linked.id(), new UpdateAcademicUnit("Linked", null, null, 1, root.id()));
      academic.purgeAcademicUnit(unaffected.id(), 1, "Bearer test");
      assertThat(pages.register("academicUnits", Map.of("deleted", "true")).items())
          .extracting(row -> row.get("id"))
          .doesNotContain(unaffected.id());
      assertThat(
              db.queryForObject(
                  "select count(*) from academic_units_aud where id = ? and revtype = 2",
                  Integer.class,
                  unaffected.id()))
          .isOne();
    } finally {
      SecurityContextHolder.clearContext();
    }
  }

  @Test
  void rejectsInvalidRegisterScopesAndUnprivilegedDeletedRecordReads() {
    try {
      SecurityContextHolder.getContext()
          .setAuthentication(new UsernamePasswordAuthenticationToken("applicant", "", List.of()));
      assertThatThrownBy(
              () ->
                  pages.register(
                      "registrationRequirements",
                      Map.of("programmeVersionId", UUID.randomUUID().toString())))
          .isInstanceOf(AccessDeniedException.class);
      assertThatThrownBy(() -> pages.register("programmeVersions", Map.of()))
          .isInstanceOf(AccessDeniedException.class);
      assertThatThrownBy(() -> pages.lookup("modules", Map.of("deleted", "true")))
          .isInstanceOf(AccessDeniedException.class);
      for (String resource : List.of("curriculumModules", "unknown")) {
        assertThatThrownBy(() -> pages.register(resource, Map.of()))
            .isInstanceOf(IllegalArgumentException.class);
      }
      for (var params :
          List.of(
              Map.of("sort", "code desc"),
              Map.of("direction", "other"),
              Map.of("filter.unknown", "value"),
              Map.of("codes", ""),
              Map.of("codes", "a,".repeat(100)),
              Map.of("size", "101"),
              Map.of("size", "0"),
              Map.of("deleted", "true"),
              Map.of("deleted", "invalid"),
              Map.of("recommended", "true"),
              Map.of("ids", "x,".repeat(100)),
              Map.of("search", "x".repeat(251)),
              Map.of("page", "-1"),
              Map.of("page", "999999999"),
              Map.of("id", "bad"),
              Map.of("ids", ""),
              Map.of("ownerId", UUID.randomUUID().toString()),
              Map.of("unknown", "x"))) {
        assertThatThrownBy(() -> pages.register("academicYears", params))
            .isInstanceOf(IllegalArgumentException.class);
      }
    } finally {
      SecurityContextHolder.clearContext();
    }
  }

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
      case UNITS -> controller.units(file, mode, digest, scopeId, false, false);
      case PROGRAMME_LEVELS -> controller.programmeLevels(file, mode, digest);
      case PROGRAMME_TYPES -> controller.programmeTypes(file, mode, digest);
      case MODULES -> controller.modules(file, mode, digest, scopeId, false);
      case PROGRAMMES -> controller.programmes(file, mode, digest, scopeId, false);
      case VERSIONS -> controller.versions(file, mode, digest, scopeId);
      case PLACEMENTS -> controller.placements(file, mode, digest, scopeId, false);
    };
  }

  @Test
  @org.junit.jupiter.api.Order(1) // The templates seed hierarchy levels used by the branch tests.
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
        assertThat(
                imports
                    .process(PLACEMENTS, "t.csv", csv(template.exampleCsv()), PREVIEW, "")
                    .errors()
                    .getFirst()
                    .message())
            .contains("active Module");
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
    var conflicts =
        imports.process(UNITS, "same.csv", csv(UNITS.template.exampleCsv()), PREVIEW, "");
    assertThat(conflicts.errors()).extracting("row").containsExactly(2, 3);
    assertThat(conflicts.errors()).allMatch(error -> error.existingCode());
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
  void reportsEveryInvalidRowAndOnlySkipsCodesAlreadyInTheCatalogue() throws IOException {
    String header = String.join(",", UNITS.template.columns()) + "\n";
    var missing =
        imports.process(UNITS, "no-code.csv", csv(header + ",Test,COLLEGE,,,\n"), PREVIEW, "");
    assertThat(missing.errors()).extracting("row").containsExactly(2);
    var mixed =
        csv(
            header
                + "sci,Existing,COLLEGE,,,\nNEWBIO,New biology,DEPT,SCI,,\n"
                + "BAD,,UNKNOWN,GONE,,\nBROKEN,Short\nOTHER,Other,DEPT,,,\n"
                + "LOOP,Loop,DEPT,LOOP,,\nnewbio,Repeated,DEPT,SCI,,\n");
    int before = count("academic_units");
    var preview = imports.process(UNITS, "mixed.csv", mixed, PREVIEW, "");
    assertThat(preview.errors()).extracting("row").contains(2, 4, 5, 6, 7, 8);
    assertThat(preview.errors())
        .extracting("message")
        .asString()
        .contains("UNKNOWN", "GONE", "name", "columns", "cycle", "duplicate");
    var blocked = imports.process(UNITS, "mixed.csv", mixed, PREVIEW, "", null, false, true);
    assertThat(blocked.skipped()).extracting("row").containsExactly(2);
    assertThat(blocked.errors()).extracting("row").contains(4, 5, 6, 7, 8).doesNotContain(2);
    assertThatThrownBy(
            () ->
                imports.process(
                    UNITS, "mixed.csv", mixed, APPLY, blocked.digest(), null, false, true))
        .hasMessageContaining("Preview");
    assertThat(count("academic_units")).isEqualTo(before);
    var valid = csv(header + "NEWMATH,Maths,DEPT,sci,,\nSCI,Ignored,COLLEGE,,,\n");
    var file = new MockMultipartFile("file", "units.csv", "text/csv", valid);
    SecurityContextHolder.getContext()
        .setAuthentication(
            new UsernamePasswordAuthenticationToken(
                "test-staff",
                "",
                List.of(new SimpleGrantedAuthority("PERM_" + UNITS.template.permission()))));
    try {
      var checked = controller.units(file, PREVIEW, "", null, false, true);
      assertThat(checked.errors()).isEmpty();
      assertThat(checked.rowCount()).isOne();
      assertThat(checked.sample().getFirst()).containsEntry("code", "NEWMATH");
      assertThat(checked.skipped()).extracting("code").containsExactly("SCI");
      assertThatThrownBy(() -> controller.units(file, APPLY, checked.digest(), null, false, false))
          .hasMessageContaining("Preview");
      assertThatThrownBy(() -> controller.units(file, PREVIEW, "", null, true, true))
          .hasMessageContaining("parent code");
      assertThat(count("academic_units")).isEqualTo(before);
      var saved = controller.units(file, APPLY, checked.digest(), null, false, true);
      assertThat(saved.rowCount()).isOne();
      assertThat(count("academic_units")).isEqualTo(before + 1);
      assertThat(
              db.queryForObject(
                  "select p.name from academic_units c join academic_units p on p.id=c.parent_id"
                      + " where c.code='NEWMATH'",
                  String.class))
          .isEqualTo("College of Science");
      var allSkipped = controller.units(file, PREVIEW, "", null, false, true);
      assertThat(allSkipped.rowCount()).isZero();
      assertThat(allSkipped.skipped()).hasSize(2);
      assertThatThrownBy(() -> controller.units(file, APPLY, checked.digest(), null, false, true))
          .hasMessageContaining("Preview");
    } finally {
      SecurityContextHolder.clearContext();
    }
  }

  @Test
  void legacyProgrammeImportsPreserveLongCodesWithoutRelaxingNewProgrammeCreation() {
    var owner = lookup.byCode(AcademicUnit.class, "BIO");
    String header = String.join(",", PROGRAMMES.template.columns()) + "\n";
    String fields = ",Legacy Biology,BIO,BSC,UG,Biology,6,8,";
    var mixed =
        imports.process(
            PROGRAMMES,
            "legacy.csv",
            csv(
                header
                    + "ABCDEF"
                    + fields
                    + "   \n"
                    + "LEGACY1234567"
                    + fields
                    + "OLD-13\n"
                    + "BAD.CODE"
                    + fields
                    + "ORIGINAL\n"
                    + "ABCDE"
                    + fields
                    + "\n"
                    + "legacy123456"
                    + fields
                    + "OLD-12\n"),
            PREVIEW,
            "");
    assertThat(mixed.errors()).extracting("row").containsExactly(3, 4);

    assertThat(mixed.errors().getFirst().message()).contains("12");
    assertThat(mixed.rowCount()).isEqualTo(3);
    var file = csv(header + "legacy123456" + fields + "\n");
    var preview = imports.process(PROGRAMMES, "legacy.csv", file, PREVIEW, "");
    assertThat(preview.errors()).isEmpty();
    assertThat(lookup.findId(Programme.class, "LEGACY123456")).isEmpty();
    assertThat(imports.process(PROGRAMMES, "legacy.csv", file, APPLY, preview.digest()).rowCount())
        .isOne();
    var saved = setup.programmeDetail(lookup.byCode(Programme.class, "LEGACY123456"));
    assertThat(saved.code()).isEqualTo("LEGACY123456");
    assertThat(saved.legacyProgrammeCode()).isNull();
    var skip = imports.process(PROGRAMMES, "legacy.csv", file, PREVIEW, "", null, false, true);
    assertThat(skip.skipped()).extracting("code").containsExactly("legacy123456");
    var scoped = csv(header + "OLD123456789" + fields + "OLD123\n");
    var scopedPreview = imports.process(PROGRAMMES, "scoped.csv", scoped, PREVIEW, "", owner);
    assertThat(
            imports
                .process(PROGRAMMES, "scoped.csv", scoped, APPLY, scopedPreview.digest(), owner)
                .rowCount())
        .isOne();
    assertThatThrownBy(
            () ->
                setup.createProgramme(
                    new CreateProgramme(
                        owner,
                        saved.programmeTypeId(),
                        saved.programmeLevelId(),
                        "NEW123",
                        "New",
                        "Degree",
                        6,
                        8,
                        "OLD")))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("5");
    var corrected =
        setup.updateProgramme(
            saved.id(),
            new UpdateProgramme(
                owner,
                saved.programmeTypeId(),
                saved.programmeLevelId(),
                saved.code(),
                "Revised",
                "Degree",
                6,
                8,
                null,
                "Corrected programme name",
                saved.version()));
    assertThat(corrected.code()).isEqualTo(saved.code());
    assertThatThrownBy(
            () ->
                setup.updateProgramme(
                    saved.id(),
                    new UpdateProgramme(
                        owner,
                        saved.programmeTypeId(),
                        saved.programmeLevelId(),
                        "CHANGE",
                        "Revised",
                        "Degree",
                        6,
                        8,
                        "OLD-12",
                        "Change programme code",
                        corrected.version())))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("5");
    assertThat(
            setup
                .updateProgramme(
                    saved.id(),
                    new UpdateProgramme(
                        owner,
                        saved.programmeTypeId(),
                        saved.programmeLevelId(),
                        "BIO99",
                        "Revised",
                        "Degree",
                        6,
                        8,
                        null,
                        "Adopt a short code",
                        corrected.version()))
                .code())
        .isEqualTo("BIO99");
  }

  @Test
  void mapsEachProgrammeToItsDepartmentAndPreservesExistingProgrammes() throws IOException {
    String header = String.join(",", PROGRAMMES.template.columns()) + "\n";
    var faculty = lookup.byCode(AcademicUnit.class, "SCI");
    var department =
        setup.createAcademicUnit(
            new CreateAcademicUnit(
                lookup.byCode(
                    zw.ac.uz.emhare.academicsetup.domain.model.AcademicUnitType.class, "DEPT"),
                faculty,
                "MATHS",
                "Mathematics",
                null,
                null));
    String valid =
        "MTH01,Mathematics,maths,bsc,ug,Mathematics,6,8,\n"
            + "BIO02,Applied Biology,BIO,BSC,UG,Applied Biology,6,8,\n";
    String conflicts = "bsbio,Existing,BIO,BSC,UG,Biology,6,8,\n";
    int before = count("programmes");
    var invalid =
        imports.process(
            PROGRAMMES,
            "multi.csv",
            csv(
                header
                    + valid
                    + conflicts
                    + "BAD01,One,UNKNOWN,INVALID,WRONG,One,6,8,\n"
                    + "BAD02,Two,SCI,BSC,UG,Two,6,8,\n"
                    + "BAD03,Three,BIO,BSC,UG,Three,8,6,\n"
                    + "bio02,Duplicate,BIO,BSC,UG,Duplicate,6,8,\n"),
            PREVIEW,
            "",
            null,
            false,
            true);
    assertThat(invalid.errors()).extracting("row").containsExactly(5, 6, 7, 8);
    assertThat(invalid.errors().getFirst().message())
        .contains("ownerCode", "typeCode", "levelCode");
    assertThat(invalid.skipped()).extracting("row").containsExactly(4);
    assertThat(count("programmes")).isEqualTo(before);
    var file =
        new MockMultipartFile(
            "file", "programmes.csv", "text/csv", csv(header + valid + conflicts));
    SecurityContextHolder.getContext()
        .setAuthentication(
            new UsernamePasswordAuthenticationToken(
                "test-staff",
                "",
                List.of(new SimpleGrantedAuthority("PERM_" + PROGRAMMES.template.permission()))));
    try {
      var first = controller.programmes(file, PREVIEW, "", null, false);
      assertThat(first.errors())
          .singleElement()
          .satisfies(
              issue -> {
                assertThat(issue.existingCode()).isTrue();
                assertThat(issue.message()).contains("Programme code already exists");
              });
      var preview = controller.programmes(file, PREVIEW, "", null, true);
      assertThat(preview.errors()).isEmpty();
      assertThat(preview.rowCount()).isEqualTo(2);
      assertThat(count("programmes")).isEqualTo(before);
      assertThatThrownBy(
              () -> controller.programmes(file, APPLY, preview.digest(), department.id(), true))
          .hasMessageContaining("owner code");
      assertThatThrownBy(
              () -> controller.programmes(file, APPLY, preview.digest(), department.id(), false))
          .hasMessageContaining("Preview");
      var saved = controller.programmes(file, APPLY, preview.digest(), null, true);
      assertThat(saved.rowCount()).isEqualTo(2);
      assertThat(count("programmes")).isEqualTo(before + 2);
      assertThat(
              db.queryForList(
                  "select u.code from programmes p join academic_units u on"
                      + " u.id=p.owning_academic_unit_id where p.code in ('BIO02','MTH01') and"
                      + " p.status='DRAFT' order by p.code",
                  String.class))
          .containsExactly("BIO", "MATHS");
      assertThat(db.queryForObject("select name from programmes where code='BSBIO'", String.class))
          .isEqualTo("Biology");
    } finally {
      SecurityContextHolder.clearContext();
    }
  }

  @Test
  @org.junit.jupiter.api.Order(2)
  void previewsAndSavesTwoThousandAllocationsWithAudit() {
    db.update(
        """
insert into modules(id,owning_academic_unit_id,code,name,description,credit_value,academic_level,status,created_at,updated_at,version)
select gen_random_uuid(), u.id, 'BULK'||i, 'Bulk Module '||i, 'Fixture', 12, 1, 'ACTIVE', now(),now(),0
from academic_units u cross join generate_series(1,2000) i where u.code='BIO'
""");
    var data = new StringBuilder(String.join(",", PLACEMENTS.template.columns())).append("\n");
    for (int i = 1; i <= 2000; i++)
      data.append("BSBIO,2027.1,BULK")
          .append(i)
          .append(",1,COMPULSORY,12,50,")
          .append(i + 100)
          .append("\n");
    int before = count("curriculum_modules_aud");
    var bytes = csv(data.toString());
    var preview = imports.process(PLACEMENTS, "full.csv", bytes, PREVIEW, "");
    assertThat(preview.errors()).isEmpty();
    assertThat(preview.sample()).hasSize(2000);
    assertThat(preview.sample().getLast()).containsEntry("rowNumber", "2001");
    assertThat(count("curriculum_modules_aud")).isEqualTo(before);
    assertThat(imports.process(PLACEMENTS, "full.csv", bytes, APPLY, preview.digest()).rowCount())
        .isEqualTo(2000);
    assertThat(count("curriculum_modules_aud")).isEqualTo(before + 2000);
  }

  @Test
  void reviewsCurriculumAllocationsByThreeCodesAcrossDraftsAndPreservesExistingRows()
      throws Exception {
    var owner = lookup.byCode(AcademicUnit.class, "BIO");
    var programme =
        setup.createProgramme(
            new CreateProgramme(
                owner,
                lookup.byCode(
                    zw.ac.uz.emhare.academicsetup.domain.model.ProgrammeType.class, "BSC"),
                lookup.byCode(
                    zw.ac.uz.emhare.academicsetup.domain.model.ProgrammeLevel.class, "UG"),
                "BSCUR",
                "Curriculum import",
                "Degree",
                4,
                6,
                null));
    setup.createProgrammeVersion(
        programme.id(), new CreateProgrammeVersion("2027.1", LocalDate.of(2027, 1, 1), null));
    setup.createProgrammeVersion(
        programme.id(), new CreateProgrammeVersion("V2", LocalDate.of(2028, 1, 1), null));
    var module =
        setup.createAcademicModule(
            new CreateAcademicModule(
                owner, "CUR1", "Curriculum test", "Description", BigDecimal.TEN, 1, null));
    setup.createAcademicModule(
        new CreateAcademicModule(
            owner, "CUR2", "Inactive", "Description", BigDecimal.TEN, 1, null));
    setup.activateAcademicModule(module.id(), module.version());
    int before = count("curriculum_modules");
    String header = String.join(",", PLACEMENTS.template.columns()) + "\n";
    String existing = "bsbio,2027.1,bio101,2,OPTIONAL,9,,4\n";
    String good =
        header
            + existing
            + "bscur,2027.1,BIO101,1,ELECTIVE,12,50,1\n"
            + "BSCUR,v2,bio101,2,OPTIONAL,9,,1\n"
            + "BSBIO,2027.1,CUR1,1,COMPULSORY,10,,2\n";
    byte[] invalid =
        csv(
            good
                + "BSCUR,V2,BIO101,1,OPTIONAL,4,,4\n"
                + "BSBIO,2027.1,CUR2,9,OPTIONAL,10,,1\n"
                + "MISSING,NONE,UNKNOWN,bad,BAD,wrong,no,bad\n"
                + "BSCUR,V2,CUR1,0,OPTIONAL,0,101,1\n"
                + "BSCUR,MISSING,CUR1,1,OPTIONAL,5,,2\n"
                + "short,row\n"
                + ",,,2,OPTIONAL,5,,0\n");
    var missingOnly =
        imports.process(
            PLACEMENTS,
            "missing.csv",
            csv(header + "NONE,V1,INVALID,1,OPTIONAL,1,,1\n"),
            PREVIEW,
            "");
    assertThat(missingOnly.errors().getFirst().message())
        .contains("programmeCode", "versionCode", "moduleCode");
    var mixed = imports.process(PLACEMENTS, "mixed.csv", invalid, PREVIEW, "");
    assertThat(mixed.errors()).extracting("row").containsExactly(2, 6, 7, 8, 9, 10, 11, 12);
    assertThat(mixed.errors().getFirst().existingCode()).isTrue();
    assertThat(mixed.errors().get(1).message()).contains("duplicate");
    assertThat(mixed.errors().get(2).message())
        .contains("active Module", "periodNumber", "sortOrder");
    assertThat(mixed.errors().get(3).message())
        .contains(
            "programmeCode",
            "versionCode",
            "moduleCode",
            "periodNumber",
            "creditValue",
            "moduleType",
            "minimumMarkRequired",
            "sortOrder");
    assertThat(mixed.errors().get(4).message())
        .contains("periodNumber", "creditValue", "minimumMarkRequired", "sortOrder");
    assertThat(mixed.errors().get(5).message()).contains("versionCode");
    var blocked = imports.process(PLACEMENTS, "mixed.csv", invalid, PREVIEW, "", null, false, true);
    assertThat(blocked.errors()).extracting("row").containsExactly(6, 7, 8, 9, 10, 11, 12);
    assertThat(blocked.skipped()).extracting("row").containsExactly(2);
    assertThat(blocked.digest()).isEmpty();
    var file = new MockMultipartFile("file", "allocations.csv", "text/csv", csv(good));
    SecurityContextHolder.getContext()
        .setAuthentication(
            new UsernamePasswordAuthenticationToken(
                "test-staff",
                "",
                List.of(new SimpleGrantedAuthority("PERM_" + PLACEMENTS.template.permission()))));
    try {
      var preview = controller.placements(file, PREVIEW, "", null, true);
      assertThat(preview.errors()).isEmpty();
      assertThat(preview.rowCount()).isEqualTo(3);
      assertThat(preview.sample().getLast()).containsEntry("rowNumber", "5");
      assertThat(count("curriculum_modules")).isEqualTo(before);
      assertThatThrownBy(() -> controller.placements(file, APPLY, preview.digest(), null, false))
          .hasMessageContaining("Preview");
      var saved = controller.placements(file, APPLY, preview.digest(), null, true);
      assertThat(saved.rowCount()).isEqualTo(3);
      assertThat(count("curriculum_modules")).isEqualTo(before + 3);
      assertThat(
              db.queryForList(
                  "select v.version_code from curriculum_modules c join programme_versions v on"
                      + " v.id=c.programme_version_id where v.programme_id=? order by"
                      + " v.version_code",
                  String.class,
                  programme.id()))
          .containsExactly("2027.1", "V2");
      assertThatThrownBy(() -> controller.placements(file, APPLY, preview.digest(), null, true))
          .hasMessageContaining("Preview");
      var allSkipped = controller.placements(file, PREVIEW, "", null, true);
      assertThat(allSkipped.skipped()).hasSize(4);
      assertThat(allSkipped.rowCount()).isZero();
    } finally {
      SecurityContextHolder.clearContext();
    }
  }

  @Test
  void reviewsAllModuleErrorsAndImportsOnlyNewModulesUnderTheirOwnDepartments() throws IOException {
    var owner =
        setup.createAcademicUnit(
            new CreateAcademicUnit(
                lookup.byCode(
                    zw.ac.uz.emhare.academicsetup.domain.model.AcademicUnitType.class, "DEPT"),
                lookup.byCode(AcademicUnit.class, "SCI"),
                "PHYS",
                "Physics",
                null,
                null));
    String header = String.join(",", MODULES.template.columns()) + "\n";
    String existing = "bio101,Do not change,PHYS,Ignored,8,2,\n";
    String content =
        header
            + existing
            + "PH101,Physics,phys,Mechanics,12.5,1,\n"
            + "BI202,Biochemistry,BIO,Methods,10,2,\n";
    var invalid =
        csv(
            content
                + "BAD1,,UNKNOWN,,bad,wrong,\n"
                + "BAD2,Faculty,SCI,Invalid owner,10,1,\n"
                + "BAD3,Invalid credit,BIO,Invalid credit,0,101,\n"
                + "ph101,Repeated,PHYS,Repeat,10,1,\n"
                + "SHORT,Missing columns\n");
    int before = count("modules");
    var review = imports.process(MODULES, "mixed.csv", invalid, PREVIEW, "");
    assertThat(review.errors()).extracting("row").containsExactly(2, 5, 6, 7, 8, 9);
    assertThat(review.errors().getFirst().message()).contains("Module code already exists");
    assertThat(review.errors().get(1).message())
        .contains("ownerCode", "UNKNOWN", "name", "description", "creditValue", "academicLevel");
    assertThat(review.errors().get(3).message()).contains("creditValue", "academicLevel");
    var blocked = imports.process(MODULES, "mixed.csv", invalid, PREVIEW, "", null, false, true);
    assertThat(blocked.errors()).extracting("row").containsExactly(5, 6, 7, 8, 9);
    assertThat(blocked.skipped()).extracting("row").containsExactly(2);
    assertThatThrownBy(
            () ->
                imports.process(
                    MODULES, "mixed.csv", invalid, APPLY, blocked.digest(), null, false, true))
        .hasMessageContaining("Preview");
    var file = new MockMultipartFile("file", "modules.csv", "text/csv", csv(content));
    SecurityContextHolder.getContext()
        .setAuthentication(
            new UsernamePasswordAuthenticationToken(
                "test-staff",
                "",
                List.of(new SimpleGrantedAuthority("PERM_" + MODULES.template.permission()))));
    try {
      var preview = controller.modules(file, PREVIEW, "", null, true);
      assertThat(preview.errors()).isEmpty();
      assertThat(preview.skipped()).extracting("code").containsExactly("bio101");
      assertThat(preview.rowCount()).isEqualTo(2);
      assertThat(count("modules")).isEqualTo(before);
      assertThatThrownBy(() -> controller.modules(file, APPLY, preview.digest(), owner.id(), true))
          .hasMessageContaining("owner code");
      assertThatThrownBy(() -> controller.modules(file, APPLY, preview.digest(), null, false))
          .hasMessageContaining("Preview");
      var applied = controller.modules(file, APPLY, preview.digest(), null, true);
      assertThat(applied.rowCount()).isEqualTo(2);
      assertThat(
              db.queryForList(
                  "select u.code from modules m join academic_units u on"
                      + " u.id=m.owning_academic_unit_id where m.code in ('BI202','PH101') and"
                      + " m.status='DRAFT' order by m.code",
                  String.class))
          .containsExactly("BIO", "PHYS");
      assertThat(count("modules")).isEqualTo(before + 2);
      assertThat(db.queryForObject("select name from modules where code='BIO101'", String.class))
          .isEqualTo("Introductory Biology");
      var empty = controller.modules(file, PREVIEW, "", null, true);
      assertThat(empty.rowCount()).isZero();
      assertThat(empty.skipped()).hasSize(3);
      assertThatThrownBy(() -> controller.modules(file, APPLY, preview.digest(), null, true))
          .hasMessageContaining("Preview");
    } finally {
      SecurityContextHolder.clearContext();
    }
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
    var missingOwner =
        imports.process(
            MODULES,
            "bad.csv",
            csv(
                MODULES
                    .template
                    .exampleCsv()
                    .replace("BIO101", "NEWBIO")
                    .replace(",BIO,", ",MISSING,")),
            PREVIEW,
            "");
    assertThat(missingOwner.errors())
        .singleElement()
        .satisfies(issue -> assertThat(issue.message()).contains("ownerCode", "MISSING"));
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
      assertThatThrownBy(() -> controller.programmes(file, PREVIEW, "", null, false))
          .isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
      assertThatThrownBy(
              () ->
                  controller.modules(
                      new MockMultipartFile("file", new byte[512 * 1024 + 1]),
                      PREVIEW,
                      "",
                      null,
                      false))
          .hasMessageContaining("512 KiB");
    } finally {
      SecurityContextHolder.clearContext();
    }
  }

  @Test
  void importsDurationsInHalfYearsAndRejectsAmbiguousFiles() {
    var header = String.join(",", PROGRAMMES.template.columns()) + "\n";
    assertThat(header).contains("minimumDurationYears,maximumDurationYears");
    String fields = ",Biology,BIO,BSC,UG,Biology,";
    var file = csv(header + "YRS01" + fields + "1.5,3,\nYRS02" + fields + "0.5,50,");
    var preview = imports.process(PROGRAMMES, "years.csv", file, PREVIEW, "");
    assertThat(preview.errors()).isEmpty();
    assertThat(preview.sample().getFirst()).containsEntry("minimumDurationYears", "1.5");
    imports.process(PROGRAMMES, "years.csv", file, APPLY, preview.digest());
    var result = setup.programmeDetail(lookup.byCode(Programme.class, "YRS01"));
    assertThat(result.minimumDurationPeriods()).isEqualTo(3);
    assertThat(result.maximumDurationPeriods()).isEqualTo(6);
    assertThat(
            imports
                .process(
                    PROGRAMMES,
                    "years.csv",
                    csv(
                        header
                            + "BADY1"
                            + fields
                            + "1.25,3,\nBADY2"
                            + fields
                            + "0,51,\nBADY3"
                            + fields
                            + "3,2,\nBADY4"
                            + fields
                            + "abc,,\nBADY5"
                            + fields
                            + "1,51,"),
                    PREVIEW,
                    "")
                .errors())
        .hasSize(5);
    assertThatThrownBy(
            () ->
                imports.process(
                    PROGRAMMES,
                    "old.csv",
                    csv(header.replace("Years", "Periods") + "OLD" + fields + "3,4,"),
                    PREVIEW,
                    ""))
        .hasMessageContaining("minimumDurationYears");
  }

  @Test
  void correctsOnlyMatchingOriginalRowsAfterReviewAndNeverDoublesTwice() throws IOException {
    String header =
        String.join(",", PROGRAMMES.template.columns()).replace("Years", "Periods") + "\n";
    String fields = ",Original,BIO,BSC,UG,Biology,3,4,";
    var original =
        setup.importProgramme(
            new CreateProgramme(
                lookup.byCode(AcademicUnit.class, "BIO"),
                lookup.byCode(
                    zw.ac.uz.emhare.academicsetup.domain.model.ProgrammeType.class, "BSC"),
                lookup.byCode(
                    zw.ac.uz.emhare.academicsetup.domain.model.ProgrammeLevel.class, "UG"),
                "FIXME",
                "Original",
                "Biology",
                3,
                4,
                null));
    String valid = header + "FIXME" + fields + "\n";
    var file = new MockMultipartFile("file", "old.csv", "text/csv", csv(valid));
    SecurityContextHolder.getContext()
        .setAuthentication(
            new UsernamePasswordAuthenticationToken(
                "test-staff",
                "",
                List.of(new SimpleGrantedAuthority("PERM_ACADEMIC_SETUP_PROGRAMME_CREATE"))));
    try {
      assertThatThrownBy(() -> controller.correctDurations(file, PREVIEW, ""))
          .isInstanceOf(AccessDeniedException.class);
      SecurityContextHolder.getContext()
          .setAuthentication(
              new UsernamePasswordAuthenticationToken(
                  "test-staff",
                  "",
                  List.of(new SimpleGrantedAuthority("PERM_ACADEMIC_SETUP_PROGRAMME_UPDATE"))));
      var preview = controller.correctDurations(file, PREVIEW, "");
      assertThat(preview.sample())
          .singleElement()
          .satisfies(
              values ->
                  assertThat(values)
                      .containsEntry("previousMinimumYears", "1.5")
                      .containsEntry("maximumDurationYears", "4"));
      assertThat(setup.programmeDetail(original.id()).minimumDurationPeriods()).isEqualTo(3);
      var invalid =
          new MockMultipartFile(
              "file",
              "original.csv",
              "text/csv",
              csv(valid + "fixme" + fields + "\nUNKNOWN" + fields + "\n"));
      assertThat(controller.correctDurations(invalid, PREVIEW, "").errors()).hasSize(2);
      assertThatThrownBy(() -> controller.correctDurations(invalid, APPLY, preview.digest()))
          .hasMessageContaining("Preview");
      assertThatThrownBy(() -> controller.correctDurations(file, APPLY, "bad"))
          .hasMessageContaining("Preview");
      for (String changed : List.of("Original", "BIO", "BSC", "UG", "Biology", "3,4", "4,")) {
        var mismatch =
            new MockMultipartFile(
                "file", "old.csv", "text/csv", csv(valid.replace(changed, "different")));
        assertThat(controller.correctDurations(mismatch, PREVIEW, "").errors()).isNotEmpty();
      }
      for (String changed : List.of("0,4,", "5,4,", "3,51,", "3,5,", "1,4,", "3,4,OTHER")) {
        var mismatch =
            new MockMultipartFile(
                "file", "old.csv", "text/csv", csv(valid.replace("3,4,", changed)));
        assertThat(controller.correctDurations(mismatch, PREVIEW, "").errors()).hasSize(1);
      }
      var oversized =
          new MockMultipartFile("file", "old.csv", "text/csv", new byte[512 * 1024 + 1]);
      assertThatThrownBy(() -> controller.correctDurations(oversized, PREVIEW, ""))
          .hasMessageContaining("512");
      assertThat(controller.correctDurations(file, APPLY, preview.digest()).rowCount()).isOne();
      var corrected = setup.programmeDetail(original.id());
      assertThat(corrected.minimumDurationPeriods()).isEqualTo(6);
      assertThat(corrected.maximumDurationPeriods()).isEqualTo(8);
      assertThat(corrected.version()).isEqualTo(original.version() + 1);
      assertThat(setup.programmeAudit(original.id()).entries()).hasSize(2);
      assertThat(controller.correctDurations(file, PREVIEW, "").skipped()).hasSize(1);
      var partial =
          new MockMultipartFile("file", "old.csv", "text/csv", csv(valid.replace("3,4,", "3,5,")));
      assertThat(controller.correctDurations(partial, PREVIEW, "").errors()).hasSize(1);
      assertThatThrownBy(() -> controller.correctDurations(file, APPLY, preview.digest()))
          .hasMessageContaining("Preview");
    } finally {
      SecurityContextHolder.clearContext();
    }
  }

  @Test
  void correctsOldTestImportsOnce() throws IOException {
    String header = String.join(",", PROGRAMMES.template.columns()) + "\n";
    String fields = ",Original,BIO,BSC,UG,Biology,1.5,3,";
    for (String lines :
        List.of(
            "OLD1" + fields + "\nOLD2" + fields + "\nOLD3" + fields,
            "SOLO" + fields,
            "NEW1" + fields + "\nNEW2" + fields)) {
      var file = csv(header + lines);
      var preview = imports.process(PROGRAMMES, "file.csv", file, PREVIEW, "");
      imports.process(PROGRAMMES, "file.csv", file, APPLY, preview.digest());
    }
    db.update(
        "update revinfo set revtstmp=1000 where rev in (select rev from programmes_aud where code"
            + " in ('OLD1','SOLO'))");
    db.update(
        "update revinfo set revtstmp=2000000000000 where rev in (select rev from programmes_aud"
            + " where code='NEW1')");
    db.update(
        "update programmes set minimum_duration_periods=6,maximum_duration_periods=12 where"
            + " code='OLD2'");
    db.update(
        "update programmes set deleted_at=now(), deleted_by_user_id=gen_random_uuid() where"
            + " code='OLD3'");
    var migration =
        new org.springframework.core.io.ClassPathResource(
                "db/events-test/V9_1__correct_programme_years.sql")
            .getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
    db.execute(migration);
    db.execute(migration);
    assertThat(
            db.queryForList(
                "select code from programmes where code in"
                    + " ('OLD1','OLD2','OLD3','SOLO','NEW1','NEW2') and minimum_duration_periods=6"
                    + " and maximum_duration_periods=12 order by code",
                String.class))
        .containsExactly("OLD1", "OLD2");
    assertThat(
            db.queryForObject(
                "select count(*) from programmes_aud where code='OLD1' and revtype=1 and"
                    + " minimum_duration_periods=6 and maximum_duration_periods=12",
                Integer.class))
        .isOne();
    assertThat(setup.programmeAudit(lookup.byCode(Programme.class, "OLD1")).entries()).hasSize(2);
  }
}
