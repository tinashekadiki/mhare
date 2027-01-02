package zw.ac.uz.emhare.admissions.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static zw.ac.uz.emhare.admissions.reporting.application.AdmissionsDetailedExportFormat.PDF;

import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.core.convert.converter.Converter;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import zw.ac.uz.emhare.admissions.api.model.ConfigureApplicationRouteRequest;
import zw.ac.uz.emhare.admissions.domain.model.*;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.AdmissionQuotaRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ApplicationProgrammeChoiceRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ApplicationRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ProgrammeReassignmentEventRepository;
import zw.ac.uz.emhare.admissions.integration.AcademicSetupCatalogueClient;
import zw.ac.uz.emhare.admissions.integration.AcademicSetupCatalogueClient.*;
import zw.ac.uz.emhare.admissions.integration.CoreIdentityClient;
import zw.ac.uz.emhare.admissions.integration.CoreIdentityClient.*;
import zw.ac.uz.emhare.admissions.reporting.application.AdmissionsDetailedExport;
import zw.ac.uz.emhare.admissions.reporting.application.FacultySelectionSheet;
import zw.ac.uz.emhare.common.web.ApplicantCategoryLookup;

/** Actual PostgreSQL queue boundaries and recommendation hand-off. @author Tinashe K */
@Testcontainers
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@Transactional
@AutoConfigureMockMvc
@SpringBootTest(
    properties = {
      "spring.rabbitmq.listener.simple.auto-startup=false", "spring.task.scheduling.enabled=false",
      "management.health.rabbit.enabled=false", "emhare.messaging.integration-enabled=false"
    })
class AdmissionsWorkflowTasksPostgresqlTest {
  @Container
  static final PostgreSQLContainer POSTGRES =
      new PostgreSQLContainer(DockerImageName.parse("postgres:18-alpine"))
          .withDatabaseName("emhare_admissions")
          .withUsername("emhare_service")
          .withPassword("emhare_test_password");

  @Container
  static final GenericContainer<?> VALKEY =
      new GenericContainer<>("valkey/valkey:9-alpine").withExposedPorts(6379);

  @DynamicPropertySource
  static void databaseProperties(DynamicPropertyRegistry registry) {
    Flyway.configure()
        .dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
        .locations("classpath:db/migration")
        .load()
        .migrate();
    registry.add("spring.data.redis.host", VALKEY::getHost);
    registry.add("spring.data.redis.port", () -> VALKEY.getMappedPort(6379));
    registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
    registry.add("spring.datasource.username", POSTGRES::getUsername);
    registry.add("spring.datasource.password", POSTGRES::getPassword);
  }

  @Autowired AdmissionsInteractiveRegister interactive;
  @Autowired FacultySelectionSheet selectionSheet;

  @Test
  void staffMaintainsExaminationBodiesAndApplicantsOnlySeeActiveValues() throws Exception {
    var admin = jwt().authorities(new SimpleGrantedAuthority("PERM_ADMISSIONS_SETUP_MANAGE"));
    String url = "/api/admissions/qualification-reference-data/exam-bodies";
    String register = "/api/admissions/registers/examBodies";
    String lookup = "/api/admissions/lookups/examBodies";
    String body =
        """
        {"code":"regional","name":"Regional Board","active":true,"expectedVersion":0}
        """;
    http.perform(post(url).with(jwt()).contentType("application/json").content(body))
        .andExpect(status().isForbidden());
    http.perform(get(register).with(jwt())).andExpect(status().isForbidden());
    http.perform(post(url).with(admin).contentType("application/json").content(body))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.code").value("REGIONAL"));
    var id = interactive.examBodies(Map.of("code", "regional")).items().getFirst().id();
    http.perform(get(lookup).with(jwt()).param("ids", id.toString()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items[0].name").value("Regional Board"));
    String updated = body.replace("Regional Board", "Renamed Board").replace("true", "false");
    http.perform(
            put(url + "/{id}", id).with(admin).contentType("application/json").content(updated))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.version").value(1));
    http.perform(get(register).with(admin).param("search", "Renamed"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items[0].active").value(false));
    http.perform(get(lookup).with(jwt()).param("code", "REGIONAL"))
        .andExpect(jsonPath("$.totalElements").value(0));
    http.perform(put(url + "/{id}", id).with(admin).contentType("application/json").content(body))
        .andExpect(status().isConflict());
  }

  @Test
  void duplicateExaminationBodyCodesAreRejected() throws Exception {
    http.perform(
            post("/api/admissions/qualification-reference-data/exam-bodies")
                .with(jwt().authorities(new SimpleGrantedAuthority("PERM_ADMISSIONS_SETUP_MANAGE")))
                .contentType("application/json")
                .content(
                    """
                    {"code":"zimsec","name":"Duplicate","active":true,"expectedVersion":0}
                    """))
        .andExpect(status().isBadRequest());
  }

  @Test
  void interactiveLookupsRespectOwnershipAndBoundaries() {
    var app = application(false);
    var user = app.getApplicant().getUserId();
    var programme = UUID.randomUUID();
    var rule =
        new AdmissionRequirementSet(
            programme,
            app.getApplicationType(),
            app.getIntakeId(),
            "SCOPE-TEST",
            LocalDate.now(),
            null,
            BigDecimal.ONE,
            null,
            null,
            false,
            false,
            null,
            null);
    entityManager.persist(rule);
    var subject = new AdmissionSubject("SCPTEST", "Scope test", SubjectLevel.O_LEVEL, "SCIENCE");
    entityManager.persist(subject);
    entityManager.flush();
    entityManager.persist(
        new ApplicationTypeProgrammeMapping(
            app.getApplicationType(), programme, "P01", "Programme"));
    entityManager.flush();
    when(academicSetup.openProgrammeIds(0)).thenReturn(List.of(programme));
    var route = app.getApplicationType().getId();
    assertThat(
            interactive
                .startTypes(java.util.Map.of("ids", route.toString(), "size", "1"))
                .items()
                .getFirst()
                .id())
        .isEqualTo(route);
    when(coreIdentity.syncCurrentUser(any())).thenReturn(academicProfile(user, UUID.randomUUID()));
    var controller =
        new zw.ac.uz.emhare.admissions.api.controller.AdmissionsInteractiveRegisterController(
            interactive, coreIdentity);
    assertThat(controller.myRoute(null, app.getId()).id()).isEqualTo(route);
    assertThat(controller.availability("LOCAL").open()).isTrue();
    var fullPage = java.util.stream.Stream.generate(UUID::randomUUID).limit(100).toList();
    when(academicSetup.openProgrammeIds(0)).thenReturn(fullPage);
    when(academicSetup.openProgrammeIds(1)).thenReturn(List.of(programme));
    assertThat(controller.availability("LOCAL").open()).isTrue();
    assertThat(controller.startTypes(Map.of()).items()).isNotEmpty();
    when(academicSetup.openProgrammeIds(0))
        .thenReturn(java.util.Collections.nCopies(100, programme));
    assertThat(controller.availability("LOCAL").open()).isTrue();
    org.mockito.Mockito.clearInvocations(academicSetup);
    assertThat(controller.startTypes(Map.of("ids", route.toString())).items()).hasSize(1);
    org.mockito.Mockito.verify(academicSetup, org.mockito.Mockito.never()).openProgrammeIds(1);
    org.mockito.Mockito.clearInvocations(academicSetup);
    assertThat(controller.startTypes(Map.of("search", "no-such-route")).items()).isEmpty();
    org.mockito.Mockito.verifyNoInteractions(academicSetup);
    var selected =
        Map.of("applicationTypeId", route.toString(), "excludeIds", app.getIntakeId().toString());
    var intakes =
        new zw.ac.uz.emhare.admissions.integration.AcademicSetupCatalogueClient.LookupPage<
            zw.ac.uz.emhare.admissions.integration.http.AcademicSetupHttpService.OpenIntake>(
            List.of(), 0);
    var firstApplication = Map.of("applicationTypeId", route.toString());
    when(academicSetup.startIntakes(List.of(programme), firstApplication)).thenReturn(intakes);
    assertThat(interactive.startIntakes(UUID.randomUUID(), selected)).isSameAs(intakes);
    when(academicSetup.startIntakes(List.of(programme), selected)).thenReturn(intakes);
    assertThat(controller.startIntakes(null, Map.of("applicationTypeId", route.toString())))
        .isSameAs(intakes);
    assertThat(
            controller
                .startIntakes(null, Map.of("applicationTypeId", UUID.randomUUID().toString()))
                .items())
        .isEmpty();
    assertThat(controller.applications(null, Map.of()).items()).hasSize(1);
    assertThat(controller.offers(null, Map.of()).items()).isEmpty();
    assertThat(controller.managedGrades(Map.of()).items()).hasSizeLessThanOrEqualTo(25);
    assertThat(controller.grades(Map.of("level", "O_LEVEL")).items()).hasSizeLessThanOrEqualTo(25);
    assertThat(controller.grades(Map.of("level", "A_LEVEL")).items())
        .anyMatch(
            grade -> grade.pass() && grade.id().equals("A") && grade.points().intValue() == 5);
    assertThat(controller.bodies(Map.of("code", "NotConfigured")).items()).isEmpty();
    assertThat(controller.subjects(Map.of("ids", subject.getId().toString())).items()).hasSize(1);
    assertThat(
            controller
                .managedSubjects(
                    Map.of("excludeIds", subject.getId().toString(), "search", "SCPTEST"))
                .items())
        .isEmpty();
    assertThatThrownBy(() -> controller.managedSubjects(Map.of("ids", "bad,".repeat(101))))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> interactive.myRoute(UUID.randomUUID(), app.getId()))
        .isInstanceOf(IllegalArgumentException.class);
    when(academicSetup.openProgrammeIds(0)).thenReturn(List.of());
    assertThat(controller.availability("LOCAL").open()).isFalse();
    assertThat(interactive.startTypes(java.util.Map.of()).totalElements()).isZero();
    var automatic = UUID.randomUUID();
    var scope =
        new ProgrammeScope(Set.of(UUID.randomUUID()), Set.of(), Set.of(), Set.of(programme));
    app.getApplicationType().replaceProgrammeScope(scope, actor);
    entityManager.flush();
    when(academicSetup.matchingProgrammeIds(scope, Set.of(programme)))
        .thenReturn(Set.of(automatic));
    when(academicSetup.openProgrammeIds(0)).thenReturn(List.of(programme));
    assertThat(controller.startTypes(Map.of("ids", route.toString())).items()).isEmpty();
    when(academicSetup.openProgrammeIds(0)).thenReturn(List.of(automatic));
    assertThat(controller.startTypes(Map.of("ids", route.toString())).items()).hasSize(1);
    when(academicSetup.startIntakes(List.of(automatic), selected)).thenReturn(intakes);
    assertThat(controller.startIntakes(null, Map.of("applicationTypeId", route.toString())))
        .isSameAs(intakes);
    var snapshot =
        new AcademicProgrammeOption(
            programme,
            "P01",
            "Test programme",
            "Award",
            UUID.randomUUID(),
            "2026",
            UUID.randomUUID(),
            "Test faculty",
            6,
            12);
    entityManager.persist(new ApplicationProgrammeOptionSnapshot(app, snapshot, "[]"));
    var chosen =
        java.util.Map.of(
            "applicationId",
            app.getId().toString(),
            "ids",
            programme.toString(),
            "search",
            "faculty");
    assertThat(controller.myProgrammes(null, chosen).items().getFirst().id()).isEqualTo(programme);
    assertThat(interactive.programmes(UUID.randomUUID(), chosen).totalElements()).isZero();
    assertThat(controller.assistedProgrammes(chosen).totalElements()).isEqualTo(1);
    assertThat(
            interactive.grades(java.util.Map.of("level", "O_LEVEL", "ids", "A,B")).items().size())
        .isLessThanOrEqualTo(2);
    var year = UUID.randomUUID();
    when(academicSetup.getIntakeIdsForAcademicYear(year)).thenReturn(List.of(app.getIntakeId()));
    var params =
        java.util.Map.of(
            "applicationTypeId",
            app.getApplicationType().getId().toString(),
            "programmeId",
            programme.toString(),
            "academicYearId",
            year.toString(),
            "search",
            "scope",
            "size",
            "1");
    assertThat(controller.requirements(params).items().getFirst().id()).isEqualTo(rule.getId());
    assertThat(
            interactive
                .requirements(java.util.Map.of("id", rule.getId().toString(), "status", "APPROVED"))
                .totalElements())
        .isZero();
    assertThat(interactive.applications(user, java.util.Map.of("sort", "status")).totalElements())
        .isEqualTo(1);
    assertThat(interactive.applications(UUID.randomUUID(), java.util.Map.of()).items()).isEmpty();
    assertThat(
            interactive
                .offers(user, java.util.Map.of("applicationId", app.getId().toString()))
                .items())
        .isEmpty();
    var subjectParams = java.util.Map.of("level", "O_LEVEL", "ids", subject.getId().toString());
    assertThat(interactive.subjects(subjectParams, false).items().getFirst().id())
        .isEqualTo(subject.getId());
    assertThat(
            interactive
                .subjects(
                    java.util.Map.of("excludeIds", subject.getId().toString(), "search", "SCPTEST"),
                    true)
                .items())
        .isEmpty();
    assertThat(interactive.examBodies(java.util.Map.of("size", "1")).items().size())
        .isLessThanOrEqualTo(1);
    assertThat(interactive.grades(java.util.Map.of("level", "A_LEVEL", "size", "1")).items().size())
        .isLessThanOrEqualTo(1);
    assertThatThrownBy(() -> interactive.applications(user, java.util.Map.of("size", "101")))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Autowired EntityManager entityManager;
  @Autowired ApplicantRefereeInvitationService refereeInvitations;

  @Autowired ApplicationWithdrawalService withdrawals;
  @Autowired org.springframework.context.ApplicationContext context;
  @Autowired ApplicationChoiceChangeService amendments;
  @Autowired AdmissionDecisionCorrectionService corrections;
  @Autowired ApplicationIntakeMovementService intakeMoves;

  @MockitoBean
  zw.ac.uz.emhare.admissions.integration.http.RegistryOwnershipHttpService registryOwnership;

  @Autowired org.springframework.jdbc.core.simple.JdbcClient usageDatabase;

  @Test
  void countsPastReferencesEvenIfTheLinkWasRemoved() {
    var type = new ApplicationType("OLDTYPE", "Historic type", false, false);
    entityManager.persist(type);
    entityManager.flush();
    usageDatabase
        .sql("insert into revinfo (rev,revtstmp,service_name) values (-99,0,'admissions-service')")
        .update();
    usageDatabase
        .sql("insert into admission_cycles_aud(id,rev,application_type_id) values (?,-99,?)")
        .param(UUID.randomUUID())
        .param(type.getId())
        .update();
    var register = context.getBean(AdmissionsRouteRegister.class);
    assertThat(
            register
                .routes(Map.of("id", type.getId().toString()), 0, 25)
                .items()
                .getFirst()
                .hasHistory())
        .isTrue();
  }

  @Test
  void rejectsStaleOrUnsafeApplicationTypeRemoval() throws Exception {
    when(coreIdentity.syncCurrentUser(any())).thenReturn(admissionsProfile());
    var used = application(false).getApplicationType();
    entityManager.flush();
    entityManager.clear();
    var admin = jwt().authorities(new SimpleGrantedAuthority("PERM_ADMISSIONS_SETUP_MANAGE"));
    var path = "/api/admissions/application-types/{id}/retire";
    http.perform(
            post(path, used.getId())
                .with(admin)
                .contentType("application/json")
                .content("{\"action\":\"DELETE\",\"expectedVersion\":0}"))
        .andExpect(status().isConflict());
    entityManager.clear();
    assertThat(entityManager.find(ApplicationType.class, used.getId()).isActive()).isTrue();
  }

  @Test
  void preservesExemptionWhenRenamingAndRequiresExplanationForHistoricalAmendments() {
    var type = new ApplicationType("SCHOLARSHIPS", "Scholarships", false, false);
    var decided = Instant.now();
    type.recordFeeFreeDecision(actor, "Scholarships committee approved", decided);
    type.update("Scholarship intake", true, false, true, null, null, null, 0);
    assertThat(type.getFeeFreeReason()).isEqualTo("Scholarships committee approved");
    assertThat(type.getFeePolicyStatus()).isEqualTo("FEE_FREE");
    assertThat(type.getFeePolicyDecidedAt()).isEqualTo(decided);
    assertThat(type.getFeePolicyDecidedByUserId()).isEqualTo(actor);
    type.update(
        "Scholarship intake", true, false, true, UUID.randomUUID(), "REG", "Standard fee", 0);
    assertThat(type.getFeePolicyStatus()).isEqualTo("FEE_STRUCTURE");
    assertThat(type.getFeeFreeReason()).isNull();
    var used = application(false).getApplicationType();
    entityManager.flush();
    var service = context.getBean(AdmissionsSelectionOfferService.class);
    assertThatThrownBy(
            () ->
                service.updateApplicationType(
                    used.getId(),
                    "Changed",
                    false,
                    false,
                    null,
                    null,
                    null,
                    used.isActive(),
                    null,
                    used.getVersion()))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("Explain");
  }

  @Test
  void preventsRetiringChangedOrArchivedApplicationTypes() {
    var type = new ApplicationType("UNUSED", "Unused", false, false);
    assertThat(type.getRegisterStatus()).isEqualTo("ACTIVE");
    type.setActive(false);
    assertThat(type.getRegisterStatus()).isEqualTo("INACTIVE");
    assertThatThrownBy(() -> type.requireVersion(1)).isInstanceOf(IllegalStateException.class);
    type.archive(actor, Instant.now());
    assertThatThrownBy(() -> type.requireVersion(0)).isInstanceOf(IllegalStateException.class);
  }

  @Test
  @Transactional(propagation = Propagation.NOT_SUPPORTED)
  void createsConfiguredTypeAtomicallyWithServerDefaults() throws Exception {
    var admin = jwt().authorities(new SimpleGrantedAuthority("PERM_ADMISSIONS_SETUP_MANAGE"));
    when(coreIdentity.syncCurrentUser(any())).thenReturn(admissionsProfile());
    var code = "ONE-" + UUID.randomUUID();
    var level = UUID.randomUUID();
    var scope = new ProgrammeScope(Set.of(level), Set.of(), Set.of(), Set.of());
    var url = "/api/admissions/application-types/configured";
    var request =
        """
{"type":{"code":"%s","name":"New intake","requiresEmploymentHistory":false,"active":false,"requiresReferees":true},
"programmeScope":{"programmeLevelIds":["%s"],"programmeTypeIds":[],"academicUnitIds":[],"excludedProgrammeIds":[]},
"programmes":[],"researchOnly":false,"activate":true,"feeFree":true,"referenceLetterRequired":true,
"changeReason":"Approved exemption for the new intake"}
"""
            .formatted(code, level);
    http.perform(post(url).with(jwt()).contentType("application/json").content(request))
        .andExpect(status().isForbidden());
    http.perform(
            post(url)
                .with(admin)
                .contentType("application/json")
                .content(request.replace("Approved exemption for the new intake", "short")))
        .andExpect(status().isBadRequest());
    http.perform(
            post(url)
                .with(admin)
                .contentType("application/json")
                .content(request.replace("Approved exemption for the new intake", "   short   ")))
        .andExpect(status().isBadRequest());
    http.perform(
            post(url)
                .with(admin)
                .contentType("application/json")
                .content(
                    request.replace(
                        "\"requiresReferees\":true",
                        "\"requiresReferees\":true,\"financeFeeStructureId\":\""
                            + UUID.randomUUID()
                            + "\"")))
        .andExpect(status().isBadRequest());
    when(academicSetup.matchingProgrammeIds(scope, Set.of())).thenReturn(Set.of());
    http.perform(post(url).with(admin).contentType("application/json").content(request))
        .andExpect(status().is4xxClientError());
    assertThat(
            usageDatabase
                .sql("select count(*) from application_types where code=?")
                .param(code)
                .query(Long.class)
                .single())
        .isZero();
    when(academicSetup.matchingProgrammeIds(scope, Set.of())).thenReturn(Set.of(UUID.randomUUID()));
    http.perform(post(url).with(admin).contentType("application/json").content(request))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.active").value(true))
        .andExpect(jsonPath("$.referenceLetterRequired").value(true))
        .andExpect(jsonPath("$.feePolicyStatus").value("FEE_FREE"))
        .andExpect(jsonPath("$.requiredDocumentCount").value(4))
        .andExpect(
            jsonPath("$.documents[2].applicantCategoryCodes")
                .value(org.hamcrest.Matchers.containsInAnyOrder("INTERNATIONAL", "SADC", "CLE")))
        .andExpect(jsonPath("$.activeProgrammeCount").value(1));
    String draftCode = "D-" + UUID.randomUUID();
    http.perform(
            post(url)
                .with(admin)
                .contentType("application/json")
                .content(
                    request
                        .replace(code, draftCode)
                        .replace(
                            ",\n\"changeReason\":\"Approved exemption for the new intake\"", "")
                        .replace(
                            "\"activate\":true,\"feeFree\":true",
                            "\"activate\":false,\"feeFree\":false")))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.active").value(false))
        .andExpect(jsonPath("$.feePolicyStatus").value("UNCONFIGURED"));
    assertThat(
            usageDatabase
                .sql(
                    "select coalesce(r.reason, '') from application_types_aud a join revinfo r on"
                        + " a.rev=r.rev where a.code=upper(?) order by a.rev desc limit 1")
                .param(draftCode)
                .query(String.class)
                .single())
        .isEqualTo("Automatic: Inactive application route configured.");
    assertThat(
            usageDatabase
                .sql(
                    "select coalesce(r.reason, '') from application_types_aud a join revinfo r on"
                        + " a.rev=r.rev where a.code=upper(?) order by a.rev desc limit 1")
                .param(code)
                .query(String.class)
                .single())
        .isEqualTo("Approved exemption for the new intake");
  }

  @Test
  void retiresApplicationTypesWithoutLosingHistory() throws Exception {
    var admin = jwt().authorities(new SimpleGrantedAuthority("PERM_ADMISSIONS_SETUP_MANAGE"));
    when(coreIdentity.syncCurrentUser(any())).thenReturn(admissionsProfile());
    var app = application(false);
    var used = app.getApplicationType();
    var unused = new ApplicationType("UNUSED", "Unused", false, false);
    entityManager.persist(unused);
    entityManager.flush();
    var usedId = used.getId();
    var unusedId = unused.getId();
    var applicationId = app.getId();
    entityManager.clear();
    var register = "/api/admissions/registers/applicationTypes";
    var action = "/api/admissions/application-types/{id}/retire";
    var delete = "{\"action\":\"DELETE\",\"expectedVersion\":0}";
    var archive = "{\"action\":\"ARCHIVE\",\"expectedVersion\":0}";
    http.perform(get(register).with(admin).param("id", usedId.toString()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items[0].hasHistory").value(true));
    http.perform(get(register).with(admin).param("id", unusedId.toString()))
        .andExpect(jsonPath("$.items[0].hasHistory").value(false));
    http.perform(post(action, unusedId).with(jwt()).contentType("application/json").content(delete))
        .andExpect(status().isForbidden());
    http.perform(post(action, unusedId).with(admin).contentType("application/json").content(delete))
        .andExpect(status().isNoContent());
    http.perform(post(action, usedId).with(admin).contentType("application/json").content(archive))
        .andExpect(status().isNoContent());
    entityManager.clear();
    assertThat(entityManager.find(ApplicationType.class, unusedId)).isNull();
    assertThat(
            usageDatabase
                .sql("select deleted_by_user_id from application_types where id=?")
                .param(unusedId)
                .query(UUID.class)
                .single())
        .isEqualTo(actor);
    assertThat(entityManager.find(Application.class, applicationId).getApplicationType().getName())
        .isEqualTo(used.getName());
    var setup = context.getBean(AdmissionsSelectionOfferService.class);
    assertThat(setup.listApplicationTypes())
        .extracting(ApplicationTypeSummary::id)
        .doesNotContain(usedId, unusedId);
    assertThatThrownBy(
            () ->
                setup.createApplicationType(
                    "unused", "Another name", false, false, null, null, null, false))
        .isInstanceOf(IllegalStateException.class);
    http.perform(get("/api/admissions/compact-records/application-types/{id}", usedId).with(admin))
        .andExpect(status().isOk())
        .andExpect(
            jsonPath("$.details.facts[?(@.label == 'Status')].value")
                .value(org.hamcrest.Matchers.contains("ARCHIVED")));
    http.perform(get(register).with(admin).param("id", usedId.toString()))
        .andExpect(jsonPath("$.totalElements").value(0));
    http.perform(get(register).with(admin).param("id", usedId.toString()).param("archived", "true"))
        .andExpect(jsonPath("$.items[0].archived").value(true))
        .andExpect(jsonPath("$.items[0].active").value(false));
    http.perform(
            get("/api/admissions/lookups/applicationTypes")
                .with(admin)
                .param("id", usedId.toString())
                .param("archived", "true"))
        .andExpect(jsonPath("$.totalElements").value(0));
  }

  @Test
  void searchesRouteTypesBeforePagingAndScopesLookups() throws Exception {
    var admin = jwt().authorities(new SimpleGrantedAuthority("PERM_ADMISSIONS_SETUP_MANAGE"));
    var url = "/api/admissions/registers/applicationTypes";
    var selected = new ApplicationType("TST_B", "TST_Alpha", true, true, true);
    entityManager.persist(selected);
    entityManager.persist(new ApplicationType("TST_A", "TST_Beta", true, false, true));
    entityManager.persist(new ApplicationType("TST_C", "TST_Gamma", false, false, false));
    entityManager.flush();
    http.perform(
            get(url)
                .with(admin)
                .param("search", "TST_")
                .param("filter.requirements", "employment")
                .param("active", "true")
                .param("sort", "name")
                .param("direction", "desc")
                .param("page", "1")
                .param("size", "1"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items[0].code").value("TST_B"))
        .andExpect(jsonPath("$.totalElements").value(2))
        .andExpect(jsonPath("$.counts.active").isNumber());
    http.perform(
            get("/api/admissions/lookups/applicationTypes")
                .with(admin)
                .param("ids", selected.getId().toString()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items[0].name").value("TST_Alpha"))
        .andExpect(jsonPath("$.totalElements").value(1));
    http.perform(
            get(url).with(admin).param("id", selected.getId().toString()).param("active", "false"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.totalElements").value(0));
    http.perform(get(url).with(admin).param("active", "typo")).andExpect(status().isBadRequest());
    http.perform(get(url).with(admin).param("size", "101")).andExpect(status().isBadRequest());
    http.perform(get(url).with(jwt())).andExpect(status().isForbidden());
  }

  @Test
  void checksAcademicUnitReferencesAgainstTheMigratedSchema() {
    var usage =
        new zw.ac.uz.emhare.admissions.api.controller.AcademicUnitUsageController(usageDatabase);
    org.assertj.core.api.Assertions.assertThat(usage.referenced(java.util.UUID.randomUUID()))
        .isFalse();
  }

  @Test
  void programmeScopeSurvivesReloadAndSoftDeletesOnlyRemovedRules() {
    var type = application(false).getApplicationType();
    var level = UUID.randomUUID();
    var faculty = UUID.randomUUID();
    var excluded = UUID.randomUUID();
    var first = new ProgrammeScope(Set.of(level), Set.of(), Set.of(faculty), Set.of(excluded));
    type.replaceProgrammeScope(first, actor);
    entityManager.flush();
    var version = type.getVersion();
    entityManager.clear();
    var saved = entityManager.find(ApplicationType.class, type.getId());
    assertThat(saved.programmeScope()).isEqualTo(first);
    var second = new ProgrammeScope(Set.of(), Set.of(UUID.randomUUID()), Set.of(faculty), Set.of());
    saved.replaceProgrammeScope(second, actor);
    entityManager.flush();
    entityManager.clear();
    var revised = entityManager.find(ApplicationType.class, type.getId());
    assertThat(revised.getVersion()).isGreaterThan(version);
    assertThat(revised.programmeScope()).isEqualTo(second);
    assertThat(
            entityManager
                .createNativeQuery(
                    "select count(*) from application_type_programme_rules where"
                        + " application_type_id=:id and deleted_by_user_id=:actor and deleted_at is"
                        + " not null")
                .setParameter("id", type.getId())
                .setParameter("actor", actor)
                .getSingleResult())
        .isEqualTo(2L);
  }

  @Test
  @Transactional(propagation = Propagation.NOT_SUPPORTED)
  void activatingOneLevelAuditsOneRuleWithoutCreating901ExplicitMappings() {
    var transactions = new TransactionTemplate(transactionManager);
    var typeId =
        transactions.execute(
            status -> {
              var type =
                  new ApplicationType(
                      "AUTO-" + UUID.randomUUID(), "Automatic scope", false, false, false);
              entityManager.persist(type);
              return type.getId();
            });
    var levelId = UUID.randomUUID();
    var scope = new ProgrammeScope(Set.of(levelId), Set.of(), Set.of(), Set.of());
    var programmes =
        java.util.stream.IntStream.range(0, 901)
            .mapToObj(index -> UUID.randomUUID())
            .collect(java.util.stream.Collectors.toSet());
    when(academicSetup.matchingProgrammeIds(scope, Set.of())).thenReturn(programmes);
    var sections =
        List.of(
            "PERSONAL_DETAILS",
            "NEXT_OF_KIN",
            "QUALIFICATIONS",
            "PROGRAMME_CHOICES",
            "PAYMENT",
            "REVIEW_DECLARATION");
    var input =
        new ConfigureApplicationRouteRequest(
            List.of(),
            sections.stream()
                .map(
                    code ->
                        new ConfigureApplicationRouteRequest.SectionInput(
                            code, code, true, false, 0, sections.indexOf(code) + 1))
                .toList(),
            List.of(
                new ConfigureApplicationRouteRequest.DocumentInput(
                    "ID", "Identity", true, "PERSONAL_DETAILS", List.of(), 1)),
            true,
            "Council approved fee exemption",
            true,
            false,
            false,
            "Use current undergraduate programmes",
            0,
            scope);
    var routes = context.getBean(ApplicationRouteConfigurationService.class);
    var activated = routes.configure(typeId, actor, input, "token");
    assertThat(activated.activeProgrammeCount()).isEqualTo(901);
    assertThat(activated.programmes()).isEmpty();
    assertThat(routes.configuration(typeId).programmeScope()).isEqualTo(scope);
    assertThatThrownBy(() -> routes.configure(typeId, actor, input, "token"))
        .hasMessageContaining("changed by another user");
    transactions.executeWithoutResult(
        status -> {
          entityManager.find(ApplicationType.class, typeId).setActive(false);
          assertThat(
                  entityManager
                      .createNativeQuery(
                          "select count(*) from application_type_programme_rules_aud where"
                              + " application_type_id=:id and target_id=:level")
                      .setParameter("id", typeId)
                      .setParameter("level", levelId)
                      .getSingleResult())
              .isEqualTo(1L);
          assertThat(
                  entityManager
                      .createNativeQuery(
                          "select count(*) from application_type_programme_mappings where"
                              + " application_type_id=:id")
                      .setParameter("id", typeId)
                      .getSingleResult())
              .isEqualTo(0L);
        });
  }

  @Test
  void aDifferentRouteCannotCreateAnotherApplicationInTheSameIntake() {
    var first = application(false);
    var other = application(false);
    entityManager.flush();
    assertThatThrownBy(
            () ->
                entityManager
                    .createNativeQuery(
                        "update applications set applicant_id = :owner, intake_id = :intake where"
                            + " id = :other")
                    .setParameter("owner", first.getApplicant().getId())
                    .setParameter("intake", first.getIntakeId())
                    .setParameter("other", other.getId())
                    .executeUpdate())
        .hasStackTraceContaining("uk_applications_applicant_intake");
  }

  @Test
  void movesTheSameFeeFreeCaseOnceAndKeepsTheOldProgrammeChoice() {
    UUID origin = UUID.randomUUID(), destination = UUID.randomUUID(), year = UUID.randomUUID();
    var shell = application(false);
    var route = shell.getApplicationType();
    route.recordFeeFreeDecision(actor, REASON, Instant.now());
    var app =
        new Application(
            origin,
            "OLD",
            "Previous intake",
            LocalDate.now().minusDays(30),
            LocalDate.now().plusDays(7),
            3,
            shell.getApplicant(),
            route,
            "MOVE" + UUID.randomUUID().toString().substring(0, 8),
            ApplicationFeePolicySnapshot.feeFree(REASON, actor, Instant.now()));
    entityManager.persist(app);
    var original = programmeChoice(app, 1, "ORIGINAL", unit);
    var option =
        new AcademicProgrammeOption(
            UUID.randomUUID(),
            "DEST",
            "Destination programme",
            "BSc",
            UUID.randomUUID(),
            "2027",
            unit,
            "Teaching unit",
            6,
            12);
    entityManager.persist(
        new ApplicationTypeProgrammeMapping(
            route, option.programmeId(), option.programmeCode(), option.programmeName()));
    app.submit(REASON);
    entityManager.flush();
    var staff =
        new CoreCurrentUserProfile(
            admissionsProfile().user(),
            List.of(),
            List.of(),
            List.of("ADMISSIONS_CASE_READ", "ADMISSIONS_INTAKE_MOVE"),
            true);
    when(academicSetup.getAdmissionsIntake(destination))
        .thenReturn(
            new AcademicAdmissionsIntake(
                destination,
                year,
                "2027",
                "NEW",
                "Next intake",
                LocalDate.now().minusYears(2),
                LocalDate.now().plusYears(2),
                null,
                null,
                null,
                null,
                "OPEN",
                2,
                List.of(option)));
    when(registryOwnership.governsApplication(app.getId())).thenReturn(false);
    var request = UUID.randomUUID();
    var result = intakeMoves.move(app.getId(), request, origin, destination, REASON, staff, "test");
    assertThat(intakeMoves.move(app.getId(), request, origin, destination, REASON, staff, "test"))
        .isEqualTo(result);
    assertThat(result.feeDisposition()).isEqualTo("FEE_FREE");
    assertThat(app.getIntakeId()).isEqualTo(destination);
    assertThat(app.getIntakeAcademicYearId()).isEqualTo(year);
    assertThat(app.getStatus()).isEqualTo(ApplicationStatus.DRAFT);
    assertThat(app.getMaximumProgrammeChoices()).isEqualTo(2);
    assertThat(original.isDeleted()).isTrue();
    assertThat(
            entityManager
                .createNativeQuery(
                    "select count(*) from application_intake_movements where application_id=:id",
                    Long.class)
                .setParameter("id", app.getId())
                .getSingleResult())
        .isEqualTo(1L);
    org.mockito.Mockito.verify(registryOwnership).governsApplication(app.getId());
  }

  @Test
  void aCorrectionReopensTheOriginalCaseAndWithdrawsTheReviewOnce() throws Exception {
    var review = academicReview(unit);
    var application = review.getApplication();
    var caseId = application.getId();
    var originalChoice = review.getProgrammeChoice();
    var language = UUID.randomUUID();
    entityManager.persist(
        new ApplicationProgrammeEntryOptionSelection(originalChoice, language, "FRE", "French", 1));
    var preferences =
        context
            .getAutowireCapableBeanFactory()
            .createBean(ApplicantApplicationWorkspaceService.class);
    org.mockito.Mockito.doAnswer(
            call -> {
              preferences.restoreSubmittedPreferences(application, call.getArgument(1));
              return null;
            })
        .when(workspace)
        .restoreSubmittedPreferences(org.mockito.ArgumentMatchers.eq(application), any());
    entityManager.flush();
    var maker =
        new CoreCurrentUserProfile(
            academicProfile(UUID.randomUUID(), unit).user(),
            List.of(),
            List.of(),
            List.of("ADMISSIONS_CASE_READ", "ADMISSIONS_DECISION_CORRECTION_REQUEST"),
            true);
    var checker =
        new CoreCurrentUserProfile(
            academicProfile(UUID.randomUUID(), unit).user(),
            List.of(),
            List.of(),
            List.of("ADMISSIONS_CASE_READ", "ADMISSIONS_DECISION_CORRECTION_APPROVE"),
            true);
    var id = UUID.randomUUID();
    var request = corrections.request(caseId, id, REASON, maker);
    assertThat(corrections.request(caseId, id, REASON, maker)).isEqualTo(request);
    assertThat(queue(checker)).contains(application);
    when(coreIdentity.syncCurrentUser(any())).thenReturn(checker);
    http.perform(
            get("/api/admissions/workflow-tasks")
                .with(
                    jwt()
                        .authorities(
                            new SimpleGrantedAuthority("PERM_ADMISSIONS_CASE_READ"),
                            new SimpleGrantedAuthority(
                                "PERM_ADMISSIONS_DECISION_CORRECTION_APPROVE"))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content[0].applicationId").value(caseId.toString()));
    assertThat(corrections.decide(caseId, request.id(), true, REASON, checker).state())
        .isEqualTo("APPLIED");
    assertThat(corrections.decide(caseId, request.id(), true, REASON, checker).state())
        .isEqualTo("APPLIED");
    assertThat(corrections.list(caseId, maker, 0, 25, java.util.Map.of()).items())
        .singleElement()
        .satisfies(
            row -> {
              assertThat(row.originalStatus()).isEqualTo("UNDER_ACADEMIC_REVIEW");
              assertThat(row.requestedBy()).isEqualTo(maker.user().id());
              assertThat(row.decidedBy()).isEqualTo(checker.user().id());
            });
    assertThat(application.getStatus()).isEqualTo(ApplicationStatus.DRAFT);
    assertThat(review.isDeleted()).isTrue();
    assertThat(originalChoice.isDeleted()).isTrue();
    assertThat(preferences.savedPreferenceOrder(caseId))
        .containsExactly(
            new ProgrammeChoiceSelection(originalChoice.getProgrammeId(), List.of(language)));
    assertThat(choices.findCapacityOccupancyByIntakeId(application.getIntakeId())).isEmpty();
    assertThat(queue(checker)).doesNotContain(application);
    org.mockito.Mockito.verify(workspace).reopenQualificationsForApplicantCorrection(caseId);
  }

  @Test
  void approvedPreferenceChangeRechecksTheReplacementAndPreservesTheOriginalReview() {
    var review = academicReview(unit);
    var application = review.getApplication();
    var caseId = application.getId();
    var owner = academicProfile(application.getApplicant().getUserId(), unit);
    var officer =
        new CoreCurrentUserProfile(
            admissionsProfile().user(),
            List.of(),
            List.of(),
            List.of("ADMISSIONS_CASE_READ", "ADMISSIONS_CHOICE_CHANGE_DECIDE"),
            true);
    var alternate =
        new AcademicProgrammeOption(
            UUID.randomUUID(),
            "ALT",
            "Alternative programme",
            "BSc",
            UUID.randomUUID(),
            "2027",
            unit,
            "Teaching unit",
            6,
            12);
    entityManager.persist(new ApplicationProgrammeOptionSnapshot(application, alternate, "[]"));
    var window = new IntakeChoiceChangeWindow(application.getIntakeId());
    window.configure(Instant.now().minusSeconds(3600), Instant.now().plusSeconds(3600), REASON);
    entityManager.persist(window);
    entityManager.flush();

    var preferences =
        context
            .getAutowireCapableBeanFactory()
            .createBean(ApplicantApplicationWorkspaceService.class);
    org.mockito.Mockito.doAnswer(call -> preferences.savedPreferenceOrder(caseId))
        .when(workspace)
        .savedPreferenceOrder(caseId);
    var proposal = List.of(new ProgrammeChoiceSelection(alternate.programmeId(), List.of()));
    org.mockito.Mockito.doAnswer(
            call -> {
              preferences.checkProgrammeSelections(application, proposal);
              return null;
            })
        .when(workspace)
        .checkProgrammeSelections(application, proposal);
    org.mockito.Mockito.doAnswer(
            call -> {
              preferences.storeProgrammeChoices(application, actor, proposal, call.getArgument(3));
              return null;
            })
        .when(workspace)
        .storeProgrammeChoices(
            org.mockito.ArgumentMatchers.eq(application),
            org.mockito.ArgumentMatchers.eq(actor),
            org.mockito.ArgumentMatchers.eq(proposal),
            any());
    when(academicSetup.getProgrammeHierarchy(alternate.programmeId()))
        .thenReturn(hierarchy(alternate.programmeId(), unit, "NEW"));
    var requestId = UUID.randomUUID();
    amendments.request(caseId, owner, requestId, proposal, REASON);
    amendments.request(caseId, owner, requestId, proposal, REASON);
    assertThat(queue(officer)).contains(application);
    var pending =
        amendments.inspect(
            caseId, owner, false, Map.of("size", "1", "sort", "requestedAt", "direction", "desc"));
    assertThat(pending.canRequest()).isFalse();
    var change = pending.history().getFirst();
    assertThat(change.original()).isEqualTo(pending.current());
    amendments.decide(caseId, change.id(), officer, true, REASON);
    amendments.decide(caseId, change.id(), officer, true, REASON);
    entityManager.flush();
    var result =
        amendments.inspect(
            caseId, owner, false, Map.of("size", "1", "sort", "requestedAt", "direction", "desc"));
    assertThat(result.current()).isEqualTo(proposal);
    assertThat(result.history())
        .singleElement()
        .satisfies(
            item -> {
              assertThat(item.outcome()).isEqualTo("APPROVED");
              assertThat(item.original()).isEqualTo(change.original());
            });
    assertThat(queue(officer)).doesNotContain(application);
    assertThat(review.getStatus()).isEqualTo(AcademicReviewStatus.CANCELLED);
    assertThat(review.getProgrammeChoice().isDeleted()).isTrue();
    assertThat(choices.findAllByApplicationIdOrderByChoiceRankAsc(caseId))
        .filteredOn(choice -> !choice.isDeleted())
        .singleElement()
        .satisfies(
            choice ->
                assertThat(choice.getChoiceStatus())
                    .isEqualTo(ProgrammeChoiceStatus.UNDER_ACADEMIC_REVIEW));
  }

  @ParameterizedTest
  @org.junit.jupiter.params.provider.ValueSource(booleans = {true, false})
  void aWithdrawalClosesTheReviewReleasesThePlaceAndNotifiesOnce(boolean asAdministrator) {
    var review = academicReview(unit);
    var application = review.getApplication();
    var operator =
        asAdministrator
            ? administratorProfile()
            : new CoreCurrentUserProfile(
                admissionsProfile().user(),
                List.of(),
                List.of(),
                List.of("ADMISSIONS_CASE_READ", "ADMISSIONS_APPLICATION_WITHDRAW"),
                true);
    var reason = "Applicant provided a signed withdrawal instruction.";
    withdrawals.request(
        application.getId(),
        application.getApplicant().getUserId(),
        "I cannot join this intake after all.");
    assertThat(queue(operator)).contains(application);
    assertThat(choices.findCapacityOccupancyByIntakeId(application.getIntakeId())).hasSize(1);
    withdrawals.decide(application.getId(), operator, reason);
    withdrawals.decide(application.getId(), operator, reason);
    entityManager.flush();
    assertThat(application.getStatus()).isEqualTo(ApplicationStatus.WITHDRAWN);
    assertThat(review.getStatus().name()).isEqualTo("CANCELLED");
    assertThat(queue(operator)).doesNotContain(application);
    assertThat(choices.findCapacityOccupancyByIntakeId(application.getIntakeId())).isEmpty();
    assertThat(
            (Number)
                entityManager
                    .createNativeQuery(
                        "select count(*) from application_status_events where application_id=:id"
                            + " and to_status='WITHDRAWN'")
                    .setParameter("id", application.getId())
                    .getSingleResult())
        .extracting(Number::longValue)
        .isEqualTo(1L);
    assertThat(
            (Number)
                entityManager
                    .createNativeQuery(
                        "select count(*) from integration_outbox where payload::text like :key")
                    .setParameter("key", "%application-withdrawn:" + application.getId() + "%")
                    .getSingleResult())
        .extracting(Number::longValue)
        .isEqualTo(2L);
  }

  @Test
  void withdrawingACompletedNominationStopsItCountingTowardsSubmission() {
    var draft = application(false);
    var contact =
        new ApplicantReferee(
            draft.getApplicant(),
            "Reference contact",
            "Dr",
            "College",
            "Tutor",
            "referee@example.test",
            null);
    entityManager.persist(contact);
    var nomination =
        new ApplicationRefereeNomination(
            draft, contact, "College", "Tutor", "Mathematics", "Teacher");
    entityManager.persist(nomination);
    Instant now = Instant.now();
    var invitation =
        new ApplicantRefereeInvitation(
            draft,
            contact,
            null,
            UUID.randomUUID().toString(),
            "test",
            now.minusSeconds(20),
            now.plusSeconds(3600),
            1);
    invitation.submit(
        "Tutor",
        5,
        ApplicantRefereeInvitation.Recommendation.RECOMMEND,
        "Confidential response",
        true,
        now);
    entityManager.persist(invitation);
    entityManager.flush();
    assertThat(refereeInvitations.countCurrentSubmittedReferences(draft.getId())).isEqualTo(1);
    nomination.withdraw(actor);
    entityManager.flush();
    assertThat(refereeInvitations.countCurrentSubmittedReferences(draft.getId())).isZero();
    var replacement =
        new ApplicationRefereeNomination(
            draft, contact, "College", "Tutor", "Mathematics", "Teacher");
    entityManager.persist(replacement);
    entityManager.flush();
    assertThat(refereeInvitations.countCurrentSubmittedReferences(draft.getId())).isZero();
    var newInvitation = refereeInvitations.issueInvitation(draft, contact, replacement);
    assertThat(newInvitation.getId()).isNotEqualTo(invitation.getId());
    assertThat(newInvitation.getSendCount()).isEqualTo(2);
    assertThat(refereeInvitations.latestInvitations(draft.getId()))
        .containsEntry(contact.getId(), newInvitation);
    assertThat(refereeInvitations.countCurrentSubmittedReferences(draft.getId())).isZero();
    var resent = refereeInvitations.issueInvitation(draft, contact, replacement);
    assertThat(resent.getSendCount()).isEqualTo(3);
    assertThat(newInvitation.getStatus()).isEqualTo(ApplicantRefereeInvitation.Status.REVOKED);
  }

  @Test
  void confidentialReferenceResponseReviewAndFollowUpAreScopedToTheInvitation() throws Exception {
    var draft = application(false);
    var contact =
        new ApplicantReferee(
            draft.getApplicant(),
            "Reference contact",
            "Dr",
            "College",
            "Tutor",
            "private-referee@example.test",
            null);
    entityManager.persist(contact);
    var nomination =
        new ApplicationRefereeNomination(
            draft, contact, "College", "Tutor", "Mathematics", "Teacher");
    entityManager.persist(nomination);
    String token = UUID.randomUUID().toString();
    String tokenHash =
        java.util.HexFormat.of()
            .formatHex(
                java.security.MessageDigest.getInstance("SHA-256")
                    .digest(token.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
    Instant now = Instant.now();
    var invitation =
        new ApplicantRefereeInvitation(
            draft, contact, nomination, tokenHash, "test", now, now.plusSeconds(3600), 1);
    entityManager.persist(invitation);
    entityManager.flush();
    String publicUrl = "/api/admissions/referee-references/" + token;
    http.perform(get(publicUrl))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("OPENED"));
    http.perform(
            post(publicUrl)
                .contentType("application/json")
                .content(
                    """
{"relationshipToApplicant":"Tutor","yearsKnown":3,"recommendation":"RECOMMEND","comments":"Confidential opinion","declarationAccepted":true}
"""))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("SUBMITTED"))
        .andExpect(jsonPath("$.comments").doesNotExist());
    entityManager.flush();
    assertThat(refereeInvitations.countCurrentSubmittedReferences(draft.getId())).isEqualTo(1);
    String staffUrl =
        "/api/admissions/applications/"
            + draft.getId()
            + "/reference-invitations/"
            + invitation.getId();
    String rejection =
        """
        {"decision":"REJECTED","note":"Replacement required","expectedVersion":%d}
        """
            .formatted(invitation.getVersion());
    var reader = jwt().authorities(new SimpleGrantedAuthority("PERM_ADMISSIONS_CASE_READ"));
    http.perform(
            post(staffUrl + "/review")
                .with(reader)
                .contentType("application/json")
                .content(rejection))
        .andExpect(status().isForbidden());
    assertThat(refereeInvitations.countCurrentSubmittedReferences(draft.getId())).isEqualTo(1);
    var reviewer =
        jwt()
            .authorities(
                new SimpleGrantedAuthority("PERM_ADMISSIONS_CASE_READ"),
                new SimpleGrantedAuthority("PERM_ADMISSIONS_REFERENCE_VERIFY"));
    when(coreIdentity.syncCurrentUser(any())).thenReturn(admissionsProfile());
    http.perform(
            post(staffUrl + "/review")
                .with(reviewer)
                .contentType("application/json")
                .content(rejection))
        .andExpect(status().isNoContent());
    entityManager.flush();
    assertThat(refereeInvitations.countCurrentSubmittedReferences(draft.getId())).isZero();
    String followUp = "{\"expectedVersion\":" + invitation.getVersion() + "}";
    http.perform(
            post(staffUrl + "/follow-up")
                .with(reader)
                .contentType("application/json")
                .content(followUp))
        .andExpect(status().isForbidden());
    http.perform(
            post(staffUrl + "/follow-up")
                .with(reviewer)
                .contentType("application/json")
                .content(followUp))
        .andExpect(status().isNoContent());
    var replacement = refereeInvitations.latestInvitations(draft.getId()).get(contact.getId());
    assertThat(replacement.getId()).isNotEqualTo(invitation.getId());
    assertThat(replacement.getSendCount()).isEqualTo(2);
    assertThat(replacement.getStatus()).isEqualTo(ApplicantRefereeInvitation.Status.SENT);
  }

  @Autowired ApplicationRepository applications;
  @Autowired AdmissionsRollingWorkflowService workflow;
  @Autowired AdmissionsWorkItemService workItems;
  @Autowired ApplicationProgrammeChoiceRepository choices;
  @Autowired ProgrammeReassignmentEventRepository reassignmentEvents;
  @Autowired AdmissionQuotaRepository admissionQuotas;
  @Autowired PlatformTransactionManager transactionManager;
  @Autowired MockMvc http;
  @MockitoBean ApplicantCategoryLookup categories;

  @org.junit.jupiter.api.BeforeEach
  void resetLookupLimits() throws Exception {
    // MockMvc reuses the default JWT subject across otherwise independent tests.
    assertThat(VALKEY.execInContainer("valkey-cli", "FLUSHDB").getStdout().trim()).isEqualTo("OK");
  }

  @org.junit.jupiter.api.BeforeEach
  void activeApplicantCategories() {
    when(categories.active()).thenReturn(ApplicantCategoryFixtures.ACTIVE);
  }

  @Test
  void applicantCategoryRegisterUsesCurrentCoreValues() throws Exception {
    http.perform(get("/api/admissions/applications/applicant-categories").with(jwt()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[1].code").value("MATURE_ENTRY"))
        .andExpect(jsonPath("$[1].label").value("Mature Entry"))
        .andExpect(jsonPath("$[5].code").value("STAFF_ROUTE"));
    http.perform(
            get("/api/admissions/lookups/startAvailability")
                .with(jwt())
                .param("applicantCategoryCode", "DISABLED"))
        .andExpect(status().isBadRequest());
  }

  @MockitoBean CoreIdentityClient coreIdentity;
  @MockitoBean ApplicantApplicationWorkspaceService workspace;
  @MockitoBean AcademicSetupCatalogueClient academicSetup;
  @MockitoBean QualificationEligibilityService eligibility;
  private final UUID actor = UUID.randomUUID();
  private final UUID unit = UUID.randomUUID();
  private static final String REASON =
      "Verified qualification evidence supports this recommendation.";

  @Autowired AdmissionsDocumentService documentService;

  @Test
  void researchSearchAndEvidenceUseTheCaseAndItsCurrentSitting() {
    Application research = application(true, 3, true);
    Application general = application(true);
    entityManager.flush();
    UUID documentId = UUID.randomUUID();
    var sitting =
        new ApplicantQualificationSitting(
            research,
            QualificationLevel.OTHER,
            null,
            "College",
            null,
            null,
            2022,
            null,
            documentId);
    entityManager.persist(sitting);
    entityManager.flush();
    var clerk =
        new CoreCurrentUserProfile(
            admissionsProfile().user(),
            List.of(),
            List.of(),
            List.of("ADMISSIONS_RESEARCH_CASE_READ"),
            true);
    var page = workItems.list(null, null, null, null, null, null, null, 0, 1, clerk);
    assertThat(page.totalElements()).isEqualTo(1);
    assertThat(page.content().getFirst().applicationId()).isEqualTo(research.getId());
    assertThat(documentService.isCurrentResearchEvidence(research.getId(), documentId)).isTrue();
    assertThat(documentService.isCurrentResearchEvidence(general.getId(), documentId)).isFalse();
    assertThat(documentService.isCurrentResearchEvidence(research.getId(), UUID.randomUUID()))
        .isFalse();
    sitting.markDeleted(actor);
    entityManager.flush();
    assertThat(documentService.isCurrentResearchEvidence(research.getId(), documentId)).isFalse();
  }

  @Test
  void withdrawalTaskRequiresCaseScopeAndKeepsResearchOnlyStaffWithinTheirRoute() {
    var research = application(false, 3, true);
    var general = application(false);
    for (var application : List.of(research, general)) {
      withdrawals.request(application.getId(), application.getApplicant().getUserId(), REASON);
    }
    var staff = admissionsProfile().user();
    var duty = "ADMISSIONS_APPLICATION_WITHDRAW";
    assertThat(queue(new CoreCurrentUserProfile(staff, List.of(), List.of(), List.of(duty), true)))
        .isEmpty();
    assertThat(
            queue(
                new CoreCurrentUserProfile(
                    staff,
                    List.of(),
                    List.of(),
                    List.of(duty, "ADMISSIONS_RESEARCH_CASE_READ"),
                    true)))
        .containsExactly(research);
    assertThat(
            queue(
                new CoreCurrentUserProfile(
                    staff,
                    List.of(),
                    List.of(),
                    List.of(duty, "ADMISSIONS_APPLICATION_REVIEW"),
                    true)))
        .containsExactlyInAnyOrder(research, general);
    assertThat(queue(administratorProfile())).containsExactlyInAnyOrder(research, general);
  }

  @Autowired Converter<Jwt, JwtAuthenticationToken> jwtAuthenticationConverter;

  @Test
  void administratorWithNoAssignmentsCanOpenChoiceReviewThroughThePermissionManifest()
      throws Exception {
    var submitted = application(true);
    var administrator = administratorProfile();
    when(coreIdentity.syncCurrentUser(any())).thenReturn(administrator);
    var token =
        Jwt.withTokenValue("test")
            .header("alg", "RS256")
            .subject(actor.toString())
            .claim("preferred_username", administrator.user().username())
            .claim("realm_access", Map.of("roles", administrator.realmRoles()))
            .build();
    var authenticated = jwtAuthenticationConverter.convert(token);
    assertThat(
            authenticated.getAuthorities().stream()
                .map(authority -> authority.getAuthority())
                .filter(code -> code.startsWith("PERM_ADMISSIONS_"))
                .map(code -> code.substring("PERM_".length())))
        .contains(
            "ADMISSIONS_CHOICE_CHANGE_DECIDE",
            "ADMISSIONS_CASE_READ",
            "ADMISSIONS_INTAKE_MOVE",
            "ADMISSIONS_DECISION_CORRECTION_APPROVE",
            "ADMISSIONS_APPLICATION_WITHDRAW",
            "ADMISSIONS_REPORT_EXPORT")
        .allMatch(administrator::hasCapability);
    http.perform(
            get("/api/admissions/applications/{id}/choice-changes/review", submitted.getId())
                .with(authentication(authenticated)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.canRequest").value(false))
        .andExpect(jsonPath("$.history").isEmpty());
  }

  @Test
  void administratorQueueIncludesAllUnitsAndRetainsClaimAndRecommendationRules() {
    var administrator = administratorProfile();
    var submitted = application(true);
    var review = academicReview(unit);
    var second = academicReview(UUID.randomUUID());
    academicReview(unit).claim(UUID.randomUUID(), Instant.now(), 0);
    assertThat(queue(administrator))
        .containsExactlyInAnyOrder(submitted, review.getApplication(), second.getApplication());
    workflow.recommend(
        review.getApplication().getId(),
        review.getProgrammeChoice().getId(),
        "RECOMMEND_ADMIT",
        REASON,
        administrator);
    assertThat(review.getStatus()).isEqualTo(AcademicReviewStatus.RECOMMENDED);
    var recommendation =
        entityManager
            .createQuery(
                "select r from AcademicRecommendation r where r.academicReview.id = :reviewId",
                AcademicRecommendation.class)
            .setParameter("reviewId", review.getId())
            .getSingleResult();
    assertThat(recommendation.getRecommendedByUserId()).isEqualTo(actor);
    assertThat(recommendation.getReason()).isEqualTo(REASON);
    assertThat(recommendation.getRecommendedAt()).isNotNull();
    assertThat(queue(administrator))
        .containsExactlyInAnyOrder(submitted, review.getApplication(), second.getApplication());
    assertThatThrownBy(
            () ->
                workflow.recommend(
                    review.getApplication().getId(),
                    review.getProgrammeChoice().getId(),
                    "RECOMMEND_ADMIT",
                    REASON,
                    administrator))
        .isInstanceOf(IllegalStateException.class);
  }

  @Test
  void approvalInboxFiltersBeforePagingAndRejectsInactiveProfiles() throws Exception {
    var allowed = academicReview(unit);
    academicReview(UUID.randomUUID());
    entityManager.flush();
    var caller =
        jwt()
            .jwt(token -> token.subject(actor.toString()))
            .authorities(new SimpleGrantedAuthority("PERM_ADMISSIONS_ACADEMIC_UNIT_RECOMMEND"));
    when(coreIdentity.syncCurrentUser(any())).thenReturn(academicProfile(actor, unit));
    String path = "/api/admissions/approval-tasks";
    http.perform(
            get(path)
                .with(caller)
                .param("size", "1")
                .param("academicUnitId", UUID.randomUUID().toString()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items[0].id").value(allowed.getId().toString()))
        .andExpect(jsonPath("$.totalElements").value(1))
        .andExpect(jsonPath("$.pendingCount").value(1));
    http.perform(get(path).with(caller).param("search", "unknown"))
        .andExpect(jsonPath("$.totalElements").value(0))
        .andExpect(jsonPath("$.pendingCount").value(1));
    for (var inactive :
        List.of(
            new CoreCurrentUserProfile(null, List.of()),
            new CoreCurrentUserProfile(
                new CoreUserSummary(null, null, "", "", "", "ACTIVE"), List.of()),
            new CoreCurrentUserProfile(
                new CoreUserSummary(actor, null, "", "", "", "INACTIVE"), List.of()))) {
      when(coreIdentity.syncCurrentUser(any())).thenReturn(inactive);
      http.perform(get(path).with(caller)).andExpect(status().isForbidden());
    }
    http.perform(get(path)).andExpect(status().isUnauthorized());
  }

  @Test
  void httpTaskEndpointUsesTheAuthenticatedScopeAndReturnsServerPagination() throws Exception {
    academicReview(unit);
    academicReview(UUID.randomUUID());
    when(coreIdentity.syncCurrentUser(any())).thenReturn(academicProfile(actor, unit));
    http.perform(
            get("/api/admissions/workflow-tasks")
                .with(
                    staffJwt()
                        .jwt(
                            token ->
                                token
                                    .subject(actor.toString())
                                    .claim(
                                        "realm_access",
                                        Map.of("roles", List.of("admissions-officer")))))
                .param("academicUnitId", UUID.randomUUID().toString())
                .param("size", "1"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content.length()").value(1))
        .andExpect(jsonPath("$.totalElements").value(1))
        .andExpect(jsonPath("$.size").value(1));
    http.perform(get("/api/admissions/workflow-tasks")).andExpect(status().isUnauthorized());
  }

  @Test
  void recommendationHttpEndpointRemovesTheActionAndRejectsRepeatWrites() throws Exception {
    AcademicReview review = academicReview(unit);
    when(coreIdentity.syncCurrentUser(any())).thenReturn(academicProfile(actor, unit));
    String applicationPath = "/api/admissions/applications/" + review.getApplication().getId();
    String recommendationPath =
        applicationPath
            + "/choices/"
            + review.getProgrammeChoice().getId()
            + "/academic-recommendation";
    String payload = "{\"recommendation\":\"RECOMMEND_ADMIT\",\"reason\":\"" + REASON + "\"}";
    http.perform(
            post(recommendationPath)
                .with(staffJwt().jwt(token -> token.subject(actor.toString())))
                .contentType("application/json")
                .content(payload))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.academicReview.status").value("RECOMMENDED"))
        .andExpect(jsonPath("$.availableActions").isEmpty());
    http.perform(
            get("/api/admissions/workflow-tasks")
                .with(staffJwt().jwt(token -> token.subject(actor.toString()))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.totalElements").value(0));
    http.perform(
            post(recommendationPath)
                .with(staffJwt().jwt(token -> token.subject(actor.toString())))
                .contentType("application/json")
                .content(payload))
        .andExpect(status().isConflict());
  }

  @Test
  void centralSelectionDeduplicatesRootsFiltersIdsAndRespectsLeafUnits() throws Exception {
    var first = academicReview(unit);
    academicReview(unit);
    academicReview(UUID.randomUUID());
    entityManager.flush();
    when(coreIdentity.syncCurrentUser(any())).thenReturn(admissionsProfile());
    String url = "/api/admissions/work-items/selection";
    http.perform(
            get(url + "/units")
                .with(staffJwt())
                .param("ids", unit.toString())
                .param("search", " review "))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.totalElements").value(1))
        .andExpect(jsonPath("$.items[0].hasChildren").value(false));
    http.perform(get(url + "/units").with(staffJwt()).param("parentId", unit.toString()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items").isEmpty());
    var bytes =
        http.perform(post(url + "/pdf").with(staffJwt()))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsByteArray();
    try (var pdf = org.apache.pdfbox.Loader.loadPDF(bytes)) {
      assertThat(new org.apache.pdfbox.text.PDFTextStripper().getText(pdf).replace("\n", ""))
          .contains(
              first.getApplication().getApplicationNumber(),
              "UNIVERSITY OF ZIMBABWE",
              "Decision",
              "Signature",
              "Reviewed by",
              "Selected by");
    }
  }

  private AdmissionOffer acceptedFixture(OfferStatus status, String number) {
    return acceptProgramme(academicReview(unit), status, number);
  }

  private AdmissionOffer acceptProgramme(AcademicReview review, OfferStatus status, String number) {
    var app = review.getApplication();
    var choice = review.getProgrammeChoice();
    var now = Instant.now();
    entityManager.flush();
    app.recordChoiceDecision(DecisionOutcome.ADMIT, REASON);
    choice.recordDecision(DecisionOutcome.ADMIT, REASON);
    var decision =
        new ProgrammeChoiceDecision(app, choice, DecisionOutcome.ADMIT, REASON, null, actor, now);
    entityManager.persist(decision);
    entityManager.flush();
    var offer = new AdmissionOffer(app, choice, decision, "OFR-" + UUID.randomUUID());
    offer.updateTerms(
        OfferType.FIRM, null, now.plusSeconds(3600), null, null, LocalDate.of(2028, 1, 1), now);
    entityManager.persist(offer);
    entityManager.flush();
    var document = new OfferDocumentVersion(offer, 1, actor, now);
    document.store(
        UUID.randomUUID(),
        "LETTER-" + offer.getId(),
        "offers",
        offer.getId().toString(),
        "a".repeat(64),
        now);
    entityManager.persist(document);
    offer.linkCurrentDocumentVersion(document);
    offer.approve(actor, now);
    entityManager.flush();
    offer.markSent(now);
    var publication = new OfferPublication(offer, document, 1, actor, UUID.randomUUID(), now);
    entityManager.persist(publication);
    offer.publish(publication, actor, now);
    if (number != null) offer.assignRegistrationNumber(number);
    choice.markOffered(REASON);
    app.markOffered(REASON);
    entityManager.flush();
    if (status != OfferStatus.SENT) {
      var response =
          status == OfferStatus.DECLINED ? OfferResponseType.DECLINED : OfferResponseType.ACCEPTED;
      offer.respond(response);
      entityManager.persist(new OfferResponse(offer, publication, response, now, actor, null));
      app.recordOfferResponse(response, REASON);
      choice.recordOfferResponse(response, REASON);
    }
    entityManager.flush();
    if (status == OfferStatus.CONVERTED) {
      offer.requestConversion(now);
      offer.markConverted(UUID.randomUUID(), UUID.randomUUID(), number, now);
      app.markConverted(REASON);
      choice.markConverted(REASON);
    }
    entityManager.flush();
    return offer;
  }

  @Test
  void acceptedStudentsUseTheAcceptedOfferAndExportAllMatchingPages() throws Exception {
    String url = "/api/admissions/work-items/accepted-students";
    var accepted = acceptedFixture(OfferStatus.ACCEPTED, "R270001A");
    var converted = acceptedFixture(OfferStatus.CONVERTED, "R270002B");
    var sent = acceptedFixture(OfferStatus.SENT, "R270003C");
    var declined = acceptedFixture(OfferStatus.DECLINED, "R270004D");
    var child = UUID.randomUUID();
    var review =
        entityManager
            .createQuery("from AcademicReview r where r.application=:app", AcademicReview.class)
            .setParameter("app", accepted.getApplication())
            .getSingleResult();
    org.springframework.test.util.ReflectionTestUtils.setField(
        review,
        "hierarchyPathJson",
        new tools.jackson.databind.ObjectMapper()
            .writeValueAsString(
                List.of(
                    Map.of("id", unit, "code", "SCI", "name", "Science"),
                    Map.of("id", child, "code", "CS", "name", "Computing"))));
    entityManager.flush();
    when(coreIdentity.syncCurrentUser(any())).thenReturn(admissionsProfile());
    http.perform(get(url).with(staffJwt()).param("sort", "registrationNumber").param("size", "1"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.totalElements").value(2))
        .andExpect(jsonPath("$.content.length()").value(1))
        .andExpect(jsonPath("$.content[0].registrationNumber").value("R270001A"))
        .andExpect(jsonPath("$.content[0].applicantNumber").doesNotExist())
        .andExpect(jsonPath("$.content[0].outcome").value("ACCEPTED"));
    http.perform(
            get(url)
                .with(staffJwt())
                .param("page", "1")
                .param("size", "1")
                .param("sort", "registrationNumber"))
        .andExpect(jsonPath("$.content[0].outcome").value("CONVERTED"));
    http.perform(get(url + "/units").with(staffJwt()))
        .andExpect(jsonPath("$.items[0].hasChildren").value(true));
    http.perform(
            get(url + "/programmes")
                .with(staffJwt())
                .param("ids", converted.getProgrammeId().toString()))
        .andExpect(jsonPath("$.totalElements").value(1))
        .andExpect(jsonPath("$.items[0].id").value(converted.getProgrammeId().toString()));
    http.perform(get(url + "/programmes").with(staffJwt()).param("search", "task"))
        .andExpect(jsonPath("$.totalElements").value(2));
    http.perform(get(url + "/units").with(staffJwt()).param("parentId", unit.toString()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items[0].name").value("Computing"));
    http.perform(get(url + "/programmes").with(staffJwt()).param("parentId", child.toString()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.totalElements").value(1))
        .andExpect(jsonPath("$.items[0].id").value(accepted.getProgrammeId().toString()));
    http.perform(
            get(url)
                .with(staffJwt())
                .param("search", "r270001")
                .param("academicUnitId", child.toString())
                .param("intakeId", accepted.getIntakeId().toString())
                .param("programmeId", accepted.getProgrammeId().toString())
                .param("filter.programmeName", "task"))
        .andExpect(jsonPath("$.totalElements").value(1));
    http.perform(get(url).with(staffJwt()).param("programmeId", sent.getProgrammeId().toString()))
        .andExpect(jsonPath("$.totalElements").value(0));
    var bytes =
        http.perform(
                post(url + "/pdf")
                    .with(staffJwt())
                    .param("page", "1")
                    .param("size", "1")
                    .param("filter.registrationNumber", "R27")
                    .param("academicUnitId", unit.toString()))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsByteArray();
    try (var pdf = org.apache.pdfbox.Loader.loadPDF(bytes)) {
      assertThat(new org.apache.pdfbox.text.PDFTextStripper().getText(pdf).replace("\n", ""))
          .contains(
              "Outcomes report", "R270001A", "R270002B", "Task programme", "Page 1 of 1", "CAT")
          .doesNotContain(
              "Decision (Y/N)",
              "R270003C",
              "R270004D",
              declined.getApplication().getApplicationNumber());
    }
    var filtered =
        http.perform(
                post(url + "/pdf")
                    .with(staffJwt())
                    .param("academicUnitId", child.toString())
                    .param("programmeId", accepted.getProgrammeId().toString())
                    .param("intakeId", accepted.getIntakeId().toString())
                    .param("search", "R270001A"))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsByteArray();
    try (var pdf = org.apache.pdfbox.Loader.loadPDF(filtered)) {
      assertThat(new org.apache.pdfbox.text.PDFTextStripper().getText(pdf))
          .contains("Computing", "R270001A", "TASK26")
          .doesNotContain("R270002B");
    }
    http.perform(
            get(url).with(staffJwt()).param("sort", "acceptedAt").param("filter.acceptedAt", "20"))
        .andExpect(jsonPath("$.totalElements").value(2));
    http.perform(get(url).with(staffJwt()).param("sort", "applicantNumber"))
        .andExpect(status().isBadRequest());
    http.perform(post(url + "/pdf").with(staffJwt()).param("search", "no matching case"))
        .andExpect(status().isBadRequest());
  }

  @Test
  void rejectionIsSpecificToTheProgrammeEvenAfterConversionElsewhere() throws Exception {
    String url = "/api/admissions/work-items/outcomes";
    var fixture = recommendedRejection(true);
    var application = fixture.application();
    var first = fixture.rejectedChoice().getProgrammeId().toString();
    var second = fixture.lowerChoice().getProgrammeId().toString();
    when(coreIdentity.syncCurrentUser(any())).thenReturn(admissionsProfile());
    workflow.decide(
        application.getId(),
        fixture.rejectedChoice().getId(),
        "REJECT",
        REASON,
        admissionsProfile());
    entityManager.flush();
    var secondReview =
        entityManager
            .createQuery(
                "from AcademicReview r where r.programmeChoice=:choice", AcademicReview.class)
            .setParameter("choice", fixture.lowerChoice())
            .getSingleResult();
    acceptProgramme(secondReview, OfferStatus.CONVERTED, "R270005X");
    http.perform(get(url).with(staffJwt()))
        .andExpect(jsonPath("$.totalElements").value(1))
        .andExpect(jsonPath("$.content[0].outcome").value("CONVERTED"));
    http.perform(get(url).with(staffJwt()).param("programmeId", first).param("outcome", "REJECTED"))
        .andExpect(jsonPath("$.content[0].programmeCode").value("FIRST"))
        .andExpect(jsonPath("$.content[0].outcome").value("REJECTED"))
        .andExpect(jsonPath("$.content[0].registrationNumber").doesNotExist());
    http.perform(
            get(url).with(staffJwt()).param("programmeId", second).param("outcome", "ACCEPTED"))
        .andExpect(jsonPath("$.content[0].registrationNumber").value("R270005X"));
    http.perform(
            get(url).with(staffJwt()).param("programmeId", second).param("outcome", "REJECTED"))
        .andExpect(jsonPath("$.totalElements").value(0));
    var rejectedFile =
        http.perform(
                post(url + "/csv")
                    .with(staffJwt())
                    .param("programmeId", first)
                    .param("outcome", "REJECTED"))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat(rejectedFile)
        .contains("Rejected", "FIRST", application.getApplicationNumber())
        .doesNotContain("LOWER", "R270005X", "Converted");
  }

  @Test
  void outcomesGroupAcceptedAndConvertedAndRestrictDownloadsToTheFinalState() throws Exception {
    String url = "/api/admissions/work-items/outcomes";
    acceptedFixture(OfferStatus.ACCEPTED, "R270001A");
    acceptedFixture(OfferStatus.CONVERTED, "R270002B");
    acceptedFixture(OfferStatus.DECLINED, "R270003C");
    var fixture = recommendedRejection(false);
    var application = fixture.application();
    when(coreIdentity.syncCurrentUser(any())).thenReturn(admissionsProfile());
    http.perform(get(url).with(staffJwt()).param("outcome", "REJECTED"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.totalElements").value(0));
    workflow.decide(
        application.getId(),
        fixture.rejectedChoice().getId(),
        "REJECT",
        REASON,
        admissionsProfile());
    entityManager.flush();
    http.perform(get(url).with(staffJwt())).andExpect(jsonPath("$.totalElements").value(3));
    http.perform(get(url).with(staffJwt()).param("outcome", "ACCEPTED"))
        .andExpect(jsonPath("$.totalElements").value(2));
    http.perform(get(url).with(staffJwt()).param("outcome", "OFFERED"))
        .andExpect(status().isBadRequest());
    http.perform(
            get(url)
                .with(staffJwt())
                .param("outcome", "REJECTED")
                .param("programmeId", fixture.rejectedChoice().getProgrammeId().toString())
                .param("academicUnitId", unit.toString())
                .param("intakeId", application.getIntakeId().toString()))
        .andExpect(jsonPath("$.totalElements").value(1))
        .andExpect(jsonPath("$.content[0].outcome").value("REJECTED"))
        .andExpect(jsonPath("$.content[0].outcomeDate").isNotEmpty());
    var csv =
        http.perform(
                post(url + "/csv").with(staffJwt()).param("outcome", "ACCEPTED").param("size", "1"))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse();
    assertThat(csv.getContentType()).startsWith("text/csv");
    assertThat(csv.getContentAsString())
        .contains("R270001A", "R270002B", "Converted")
        .doesNotContain("R270003C", application.getApplicationNumber());
    var excel =
        http.perform(post(url + "/xlsx").with(staffJwt()).param("outcome", "REJECTED"))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse();
    try (var book =
        new org.apache.poi.xssf.usermodel.XSSFWorkbook(
            new java.io.ByteArrayInputStream(excel.getContentAsByteArray()))) {
      var sheet = book.getSheetAt(0);
      assertThat(sheet.getLastRowNum()).isEqualTo(5);
      assertThat(sheet.getRow(sheet.getLastRowNum()).getCell(1).getStringCellValue())
          .isEqualTo(application.getApplicationNumber());
    }
    var pdf =
        http.perform(post(url + "/pdf").with(staffJwt()).param("outcome", "REJECTED"))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse();
    try (var doc = org.apache.pdfbox.Loader.loadPDF(pdf.getContentAsByteArray())) {
      assertThat(new org.apache.pdfbox.text.PDFTextStripper().getText(doc).replace("\n", ""))
          .contains("Rejected", application.getApplicationNumber())
          .doesNotContain("R270001A");
    }
    http.perform(
            post(url + "/xlsx")
                .with(jwt().authorities(new SimpleGrantedAuthority("PERM_ADMISSIONS_CASE_READ"))))
        .andExpect(status().isForbidden());
  }

  @Test
  void acceptedStudentsRespectCentralCaseAndExportPermissions() throws Exception {
    String url = "/api/admissions/work-items/accepted-students";
    when(coreIdentity.syncCurrentUser(any())).thenReturn(academicProfile(actor, unit));
    http.perform(get(url).with(staffJwt())).andExpect(status().isForbidden());
    http.perform(get(url + "/units").with(staffJwt())).andExpect(status().isForbidden());
    http.perform(post(url + "/pdf").with(staffJwt())).andExpect(status().isForbidden());
    when(coreIdentity.syncCurrentUser(any())).thenReturn(admissionsProfile());
    http.perform(
            post(url + "/pdf")
                .with(jwt().authorities(new SimpleGrantedAuthority("PERM_ADMISSIONS_CASE_READ"))))
        .andExpect(status().isForbidden());
  }

  @Test
  void selectionSheetGroupsConcurrentReviewsByApplicationAndKeepsScopedRanks() throws Exception {
    var application = application(false, 3);
    var first = programmeChoice(application, 1, "AEROV", UUID.randomUUID());
    var second = programmeChoice(application, 2, "BEDHSMPA", unit);
    var third = programmeChoice(application, 3, "BEDMWK", unit);
    entityManager.flush();
    application.submit(REASON);
    application.moveToUnderReview(actor, REASON);
    application.applyEvaluationOutcome(true, true, REASON);
    application.enterAcademicReview(REASON);
    for (var choice : List.of(third, first, second)) {
      choice.enterAcademicReview();
      review(application, choice, choice.getOwningAcademicUnitId());
    }
    entityManager.flush();
    var central = admissionsProfile();
    var faculty = academicProfile(actor, unit);
    var all = selectionSheet.export(central, Map.of(), PDF);
    java.nio.file.Files.write(
        java.nio.file.Path.of("target/faculty-selection-concurrent.pdf"), all.content());
    assertThat(selectionText(all))
        .containsOnlyOnce("Task Applicant")
        .containsOnlyOnce(application.getApplicationNumber())
        .containsOnlyOnce("Decision")
        .containsSubsequence("1. AEROV", "2. BEDHSMPA", "3. BEDMWK")
        .doesNotContainIgnoringCase("rejected");
    assertThat(selectionText(selectionSheet.export(faculty, Map.of(), PDF)))
        .containsOnlyOnce("Task Applicant")
        .containsSubsequence("2. BEDHSMPA", "3. BEDMWK")
        .doesNotContain("AEROV");
    assertThat(selectionText(selectionSheet.export(central, Map.of("choiceRanks", "1,3"), PDF)))
        .containsSubsequence("1. AEROV", "3. BEDMWK")
        .doesNotContain("BEDHSMPA");
    assertThat(
            selectionText(
                selectionSheet.export(faculty, Map.of("filter.programmeName", "bedmwk"), PDF)))
        .contains("BEDMWK")
        .doesNotContain("AEROV", "BEDHSMPA");
    when(coreIdentity.syncCurrentUser(any())).thenReturn(faculty);
    http.perform(get("/api/admissions/work-items").param("selection", "true").with(staffJwt()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.totalElements").value(1))
        .andExpect(jsonPath("$.content[0].choiceRank").value(2))
        .andExpect(
            jsonPath("$.content[0].selectionChoices[*].programmeCode")
                .value(org.hamcrest.Matchers.contains("BEDHSMPA", "BEDMWK")));
    http.perform(
            get("/api/admissions/work-items")
                .param("selection", "true")
                .param("choiceRanks", "3")
                .with(staffJwt()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content[0].programmeCode").value("BEDMWK"))
        .andExpect(
            jsonPath("$.content[0].selectionChoices[*].choiceRank")
                .value(org.hamcrest.Matchers.contains(3)));
    http.perform(
            get("/api/admissions/work-items")
                .param("selection", "true")
                .param("filter.programmeName", "AEROV")
                .with(staffJwt()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.totalElements").value(0));
  }

  private String selectionText(AdmissionsDetailedExport file) throws Exception {
    try (var pdf = org.apache.pdfbox.Loader.loadPDF(file.content())) {
      return new org.apache.pdfbox.text.PDFTextStripper().getText(pdf).replace("\n", "");
    }
  }

  @Test
  void selectionSheetFollowsTheScopedHierarchyAndTheActiveChoice() throws Exception {
    var review = academicReview(unit);
    var other = academicReview(UUID.randomUUID());
    org.springframework.test.util.ReflectionTestUtils.setField(
        review.getApplication().getApplicant(), "applicantNumber", "A793526");
    var sitting =
        new ApplicantQualificationSitting(
            review.getApplication(), QualificationLevel.A_LEVEL, null, null, null, 2026);
    entityManager.persist(sitting);
    entityManager.persist(
        new ApplicantQualificationResult(
            sitting, null, "Mathematics", "A", java.math.BigDecimal.ZERO, null, null));
    for (int year : List.of(2023, 2024)) {
      var schoolExam =
          new ApplicantQualificationSitting(
              review.getApplication(), QualificationLevel.O_LEVEL, null, null, null, year);
      entityManager.persist(schoolExam);
      entityManager.persist(
          new ApplicantQualificationResult(
              schoolExam,
              null,
              "English",
              year == 2023 ? "C" : "A",
              new BigDecimal("72.50"),
              null,
              null));
    }
    var diploma =
        new ApplicantQualificationSitting(
            review.getApplication(), QualificationLevel.DIPLOMA, null, null, null, 2025);
    diploma.updateAwardDetails(QualificationAwardType.DIPLOMA, "Computing");
    entityManager.persist(diploma);
    UUID school = UUID.randomUUID();
    var path =
        List.of(
            Map.of("id", unit, "name", "Faculty", "code", "FAC"),
            Map.of("id", school, "name", "Computing", "code", "CS"));
    org.springframework.test.util.ReflectionTestUtils.setField(
        review,
        "hierarchyPathJson",
        new tools.jackson.databind.ObjectMapper().writeValueAsString(path));
    entityManager.flush();
    var profile = academicProfile(actor, school);
    when(coreIdentity.syncCurrentUser(any())).thenReturn(profile);
    String url = "/api/admissions/work-items/selection";
    http.perform(get(url + "/units").with(staffJwt()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.totalElements").value(1))
        .andExpect(jsonPath("$.items[0].name").value("Computing"));
    http.perform(get(url + "/programmes").param("parentId", school.toString()).with(staffJwt()))
        .andExpect(status().isOk())
        .andExpect(
            jsonPath("$.items[0].id")
                .value(review.getProgrammeChoice().getProgrammeId().toString()));
    http.perform(
            get("/api/admissions/work-items")
                .with(staffJwt())
                .param("selection", "true")
                .param("academicUnitId", school.toString())
                .param("programmeId", review.getProgrammeChoice().getProgrammeId().toString()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.totalElements").value(1))
        .andExpect(jsonPath("$.content[0].applicantNumber").doesNotExist())
        .andExpect(jsonPath("$.content[0].choiceRank").value(1));
    var spreadsheet =
        http.perform(post(url + "/csv").with(staffJwt()).param("academicUnitId", school.toString()))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat(spreadsheet)
        .contains(
            "Computing · Faculty", "English C (72.5)", "English A (72.5)", "Mathematics A (0)")
        .doesNotContain("A793526", other.getApplication().getApplicationNumber());
    var bytes =
        http.perform(
                post(url + "/pdf")
                    .with(staffJwt())
                    .param("academicUnitId", school.toString())
                    .param("intakeId", review.getApplication().getIntakeId().toString())
                    .param("filter.programmeName", "Task")
                    .param("sort", "applicationNumber"))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsByteArray();
    try (var pdf = org.apache.pdfbox.Loader.loadPDF(bytes)) {
      assertThat(new org.apache.pdfbox.text.PDFTextStripper().getText(pdf).replace("\n", ""))
          .contains(
              "Faculty selection",
              review.getApplication().getApplicationNumber(),
              "Decision",
              "O Level",
              "A Level",
              "2023",
              "2024",
              "English C (72.5)",
              "English A (72.5)",
              "Diploma",
              "Computing",
              "Mathematics A (0)",
              "Signature",
              "Reviewed by",
              "Selected by",
              "CAT",
              "Page 1 of 1",
              "AS AT")
          .doesNotContain(
              "A793526",
              "Applicant number",
              "OPERATIONAL REPORT",
              "Report detail",
              "Internal operational report",
              "report row")
          .doesNotContain(other.getApplication().getApplicationNumber());
    }
    http.perform(
            post(url + "/pdf").with(staffJwt()).param("intakeId", UUID.randomUUID().toString()))
        .andExpect(status().isBadRequest());
    http.perform(
            post(url + "/pdf")
                .with(staffJwt())
                .param("programmeId", other.getProgrammeChoice().getProgrammeId().toString()))
        .andExpect(status().isBadRequest());
    workflow.recommend(
        review.getApplication().getId(),
        review.getProgrammeChoice().getId(),
        "RECOMMEND_ADMIT",
        REASON,
        profile);
  }

  @Test
  void lowerPreferencesDoNotMoveAcademicWorkBackToEligibility() throws Exception {
    when(coreIdentity.syncCurrentUser(any())).thenReturn(academicProfile(actor, unit));
    var application = application(false, 3);
    var first = programmeChoice(application, 1, "HFM", unit);
    for (int rank = 2; rank <= 3; rank++) {
      programmeChoice(application, rank, "OTHER" + rank, unit)
          .recordEvaluation(EvaluationStatus.REQUIRES_REVIEW, "No applicable requirement set.");
    }
    entityManager.flush();
    application.submit(REASON);
    application.moveToUnderReview(actor, REASON);
    application.applyEvaluationOutcome(true, false, REASON);
    application.enterAcademicReview(REASON);
    first.enterAcademicReview();
    review(application, first, unit);
    entityManager.flush();

    for (String endpoint : List.of("work-items", "workflow-tasks")) {
      http.perform(
              get("/api/admissions/" + endpoint)
                  .with(staffJwt())
                  .param("filter.stage", "Academic review"))
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.totalElements").value(1))
          .andExpect(jsonPath("$.content[0].stage").value("ACADEMIC_REVIEW"))
          .andExpect(jsonPath("$.content[0].programmeCode").value("HFM"))
          .andExpect(jsonPath("$.content[0].blockers").isEmpty());
      http.perform(
              get("/api/admissions/" + endpoint)
                  .with(staffJwt())
                  .param("filter.stage", "Eligibility"))
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.totalElements").value(0));
    }
  }

  @Test
  void registerColumnsFilterAndOrderScopedRowsBeforePaging() throws Exception {
    when(coreIdentity.syncCurrentUser(any())).thenReturn(academicProfile(actor, unit));
    var references =
        java.util.stream.IntStream.range(0, 4)
            .mapToObj(index -> academicReview(unit).getApplication().getApplicationNumber())
            .sorted()
            .toList();
    academicReview(UUID.randomUUID());
    application(true);
    entityManager.flush();
    for (String endpoint : List.of("work-items", "workflow-tasks")) {
      for (int index = 0; index < 2; index++) {
        http.perform(
                get("/api/admissions/" + endpoint)
                    .with(staffJwt())
                    .param("page", String.valueOf(index))
                    .param("size", "2")
                    .param("filter.applicantName", "TASK applicant")
                    .param("filter.stage", "Academic review")
                    .param("filter.programmeName", "task prog")
                    .param("filter.applicationNumber", "task")
                    .param("sort", "applicationNumber")
                    .param("direction", "desc"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.totalElements").value(4))
            .andExpect(
                jsonPath("$.content[0].applicationNumber").value(references.get(3 - index * 2)));
      }
      http.perform(
              get("/api/admissions/" + endpoint)
                  .with(staffJwt())
                  .param("filter.applicationNumber", references.getFirst()))
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.totalElements").value(1));
    }
    for (String sort :
        List.of(
            "applicantName",
            "programmeName",
            "stage",
            "paymentState",
            "points",
            "lastActivityAt",
            "intakeCode")) {
      http.perform(
              get("/api/admissions/work-items")
                  .with(staffJwt())
                  .param("sort", sort)
                  .param("filter.intakeCode", "application")
                  .param("filter.paymentState", "not required")
                  .param(
                      "filter.lastActivityAt", Integer.toString(java.time.Year.now().getValue())))
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.totalElements").value(4));
    }
    http.perform(get("/api/admissions/work-items").with(staffJwt()).param("filter.points", "99"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.totalElements").value(0));
    for (String sort :
        List.of(
            "displayName",
            "primaryEmail",
            "applicantCategoryCode",
            "latestApplicationNumber",
            "profileCompletenessPercentage",
            "updatedAt")) {
      http.perform(
              get("/api/admissions/applicants")
                  .with(staffJwt())
                  .param("sort", sort)
                  .param("search", "task")
                  .param("category", "local")
                  .param("applicationStatus", "SUBMITTED")
                  .param("filter.primaryEmail", "@example")
                  .param("filter.displayName", "task applicant")
                  .param("filter.applicantCategoryCode", "local")
                  .param("filter.profileCompletenessPercentage", "30%")
                  .param("filter.latestApplicationNumber", "task26")
                  .param("filter.updatedAt", Integer.toString(java.time.Year.now().getValue())))
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.totalElements").value(1));
    }
    http.perform(
            get("/api/admissions/applicants")
                .with(staffJwt())
                .param("page", "1")
                .param("size", "2")
                .param("filter.latestApplicationNumber", "under academic review")
                .param("sort", "latestApplicationNumber")
                .param("direction", "desc"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.totalElements").value(5))
        .andExpect(jsonPath("$.content.length()").value(2));
    http.perform(
            get("/api/admissions/applicants")
                .with(staffJwt())
                .param("search", "Task")
                .param("filter.primaryEmail", "%"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.totalElements").value(0));
    http.perform(
            get("/api/admissions/applicants")
                .with(staffJwt())
                .param("filter.displayName", "x".repeat(201)))
        .andExpect(status().isBadRequest());
    http.perform(get("/api/admissions/workflow-tasks").with(staffJwt()).param("sort", "points"))
        .andExpect(status().isBadRequest());
    for (String endpoint : List.of("applicants", "work-items", "workflow-tasks")) {
      for (String parameter : List.of("sort", "direction", "filter.unknown")) {
        http.perform(
                get("/api/admissions/" + endpoint).with(staffJwt()).param(parameter, "unknown"))
            .andExpect(status().isBadRequest());
      }
    }
  }

  @Test
  void assignedAcademicQueueIsFilteredBeforePaginationAndSearch() {
    for (int index = 0; index < 13; index++) academicReview(unit);
    academicReview(UUID.randomUUID());
    application(true);
    var profile = academicProfile(actor, unit);
    var first = workItems.listMyTasks(null, 0, 10, profile);
    var second = workItems.listMyTasks(null, 1, 10, profile);
    assertThat(first.totalElements()).isEqualTo(13);
    assertThat(first.totalPages()).isEqualTo(2);
    assertThat(first.content()).hasSize(10);
    assertThat(second.content()).hasSize(3).doesNotContainAnyElementsOf(first.content());
    assertThat(
            workItems
                .listMyTasks(first.content().get(0).applicationNumber(), 0, 10, profile)
                .totalElements())
        .isEqualTo(1);
    assertThat(workItems.listMyTasks(null, -1, 1000, profile).size()).isEqualTo(100);
    assertThat(workItems.listMyTasks(null, 0, 0, profile).size()).isEqualTo(1);
  }

  @ParameterizedTest
  @EnumSource(RecommendationOutcome.class)
  void recommendationRemovesTheAcademicTaskAndHandsItToAdmissions(RecommendationOutcome outcome) {
    AcademicReview review = academicReview(unit);
    var profile = academicProfile(actor, unit);
    assertThat(queue(profile)).containsExactly(review.getApplication());
    workflow.recommend(
        review.getApplication().getId(),
        review.getProgrammeChoice().getId(),
        outcome.name(),
        REASON,
        profile);
    entityManager.flush();
    assertThat(queue(profile)).isEmpty();
    assertThat(queue(academicProfile(UUID.randomUUID(), unit))).isEmpty();
    assertThat(queue(admissionsProfile())).containsExactly(review.getApplication());
    assertThatThrownBy(
            () ->
                workflow.recommend(
                    review.getApplication().getId(),
                    review.getProgrammeChoice().getId(),
                    outcome.name(),
                    REASON,
                    profile))
        .isInstanceOf(IllegalStateException.class);
  }

  @Autowired zw.ac.uz.emhare.common.security.permission.PermissionManifestScanner scanner;

  @Test
  void academicUnitStaffCanKeepAllAdmissionsGrantsWhenEditingTheirRole() {
    var scopes =
        scanner.manifest().capabilities().stream()
            .collect(Collectors.toMap(entry -> entry.code(), entry -> entry.allowedScopeTypes()));
    assertThat(scopes.get("ADMISSIONS_APPLICATION_REVIEW"))
        .containsExactlyInAnyOrder("INSTITUTION", "ACADEMIC_UNIT");
    assertThat(scopes.get("ADMISSIONS_ACADEMIC_UNIT_RECOMMEND")).containsExactly("ACADEMIC_UNIT");
    assertThat(scopes.get("ADMISSIONS_DECISION_MAKE")).contains("ACADEMIC_UNIT");
  }

  @Test
  void publishesBothDecisionScopesWithoutReducingRisk() {
    var permission =
        scanner.manifest().capabilities().stream()
            .filter(entry -> entry.code().equals("ADMISSIONS_DECISION_MAKE"))
            .findFirst()
            .orElseThrow();
    assertThat(permission.allowedScopeTypes())
        .containsExactlyInAnyOrder("INSTITUTION", "ACADEMIC_UNIT");
    assertThat(permission.riskLevel()).isEqualTo("CRITICAL");
  }

  private CoreCurrentUserProfile decisionMaker(UUID decisionUnit) {
    var staff = academicProfile(actor, unit);
    var grant =
        new AuthorizationGrantSummary(
            UUID.randomUUID(),
            "ACADEMIC_UNIT_STAFF",
            "ADMISSIONS_DECISION_MAKE",
            "ACADEMIC_UNIT",
            decisionUnit);
    return new CoreCurrentUserProfile(
        staff.user(),
        staff.roleAssignments(),
        List.of(),
        List.of("ADMISSIONS_ACADEMIC_UNIT_RECOMMEND", "ADMISSIONS_DECISION_MAKE"),
        true,
        new AuthorizationAccessSummary(actor, List.of(grant), List.of(), 1));
  }

  @Test
  void decisionsRespectTheirOwnUnitGrantInCasesAndBothTaskQueues() throws Exception {
    var own = academicReview(unit);
    var other = academicReview(UUID.randomUUID());
    for (var review : List.of(own, other)) {
      workflow.recommend(
          review.getApplication().getId(),
          review.getProgrammeChoice().getId(),
          "RECOMMEND_ADMIT",
          REASON,
          academicProfile(actor, review.getRecommendationAcademicUnitId()));
    }
    entityManager.flush();
    var staff = decisionMaker(unit);
    assertThat(queue(staff)).containsExactly(own.getApplication());
    assertThat(workItems.get(own.getApplication().getId(), staff).availableActions())
        .contains("RECORD_ADMISSION_DECISION", "RETURN_ACADEMIC_RECOMMENDATION");
    assertThat(
            workItems
                .get(own.getApplication().getId(), decisionMaker(UUID.randomUUID()))
                .availableActions())
        .doesNotContain("RECORD_ADMISSION_DECISION", "RETURN_ACADEMIC_RECOMMENDATION");
    when(coreIdentity.syncCurrentUser(any())).thenReturn(staff);
    var caller =
        jwt()
            .jwt(token -> token.subject(actor.toString()))
            .authorities(new SimpleGrantedAuthority("PERM_ADMISSIONS_DECISION_MAKE"));
    http.perform(get("/api/admissions/approval-tasks").with(caller))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.pendingCount").value(1))
        .andExpect(
            jsonPath("$.items[0].destination")
                .value("/operations/admissions/" + own.getApplication().getId()));
  }

  @Test
  void unitDecisionPermissionDoesNotPermitReturningOrDecidingOtherUnits() throws Exception {
    var review = academicReview(unit);
    workflow.recommend(
        review.getApplication().getId(),
        review.getProgrammeChoice().getId(),
        "RECOMMEND_ADMIT",
        REASON,
        academicProfile(actor, unit));
    entityManager.flush();
    when(coreIdentity.syncCurrentUser(any())).thenReturn(decisionMaker(UUID.randomUUID()));
    var url =
        "/api/admissions/applications/"
            + review.getApplication().getId()
            + "/choices/"
            + review.getProgrammeChoice().getId();
    http.perform(
            post(url + "/academic-recommendation/return")
                .with(staffJwt())
                .contentType("application/json")
                .content("{\"reason\":\"" + REASON + "\"}"))
        .andExpect(status().isForbidden());
    http.perform(
            post(url + "/decision")
                .with(staffJwt())
                .contentType("application/json")
                .content("{\"decision\":\"ADMIT\",\"reason\":\"" + REASON + "\"}"))
        .andExpect(status().isForbidden());
    assertThat(review.getStatus()).isEqualTo(AcademicReviewStatus.RECOMMENDED);
  }

  @Test
  void unitDecisionMakerCanDecideAnInScopePendingRecommendation() throws Exception {
    var review = academicReview(unit);
    var applicationId = review.getApplication().getId();
    var choiceId = review.getProgrammeChoice().getId();
    workflow.recommend(
        applicationId,
        choiceId,
        "RECOMMEND_REJECT",
        REASON,
        academicProfile(UUID.randomUUID(), unit));
    entityManager.flush();
    when(coreIdentity.syncCurrentUser(any())).thenReturn(decisionMaker(unit));
    http.perform(
            post("/api/admissions/applications/"
                    + applicationId
                    + "/choices/"
                    + choiceId
                    + "/decision")
                .with(
                    jwt().authorities(new SimpleGrantedAuthority("PERM_ADMISSIONS_DECISION_MAKE")))
                .contentType("application/json")
                .content("{\"decision\":\"REJECT\",\"reason\":\"" + REASON + "\"}"))
        .andExpect(status().isOk());
    assertThat(review.getStatus()).isEqualTo(AcademicReviewStatus.COMPLETED);
    assertThat(queue(decisionMaker(unit))).isEmpty();
  }

  @Test
  void decisionMakerCanExplicitlyReopenARecommendedTask() {
    AcademicReview review = academicReview(unit);
    var profile = academicProfile(actor, unit);
    workflow.recommend(
        review.getApplication().getId(),
        review.getProgrammeChoice().getId(),
        "RECOMMEND_ADMIT",
        REASON,
        profile);
    workflow.returnRecommendation(
        review.getApplication().getId(),
        review.getProgrammeChoice().getId(),
        REASON,
        admissionsProfile());
    assertThat(queue(profile)).containsExactly(review.getApplication());
    assertThat(queue(admissionsProfile())).isEmpty();
  }

  @Test
  void approvedRejectionTransfersVisibilityOnlyToNextPreferenceWithoutQuota() throws Exception {
    RejectionFixture fixture = recommendedRejection(true);
    var previousFaculty = academicProfile(actor, unit);
    var nextFaculty = academicProfile(actor, fixture.lowerChoice().getOwningAcademicUnitId());
    assertThat(
            workItems
                .list(null, null, null, null, null, null, null, 0, 10, nextFaculty)
                .totalElements())
        .isZero();
    assertThat(
            workItems
                .list(
                    null,
                    null,
                    null,
                    null,
                    null,
                    fixture.lowerChoice().getProgrammeId(),
                    null,
                    0,
                    10,
                    previousFaculty)
                .totalElements())
        .isZero();
    when(coreIdentity.syncCurrentUser(any())).thenReturn(admissionsProfile());
    http.perform(
            post("/api/admissions/applications/"
                    + fixture.application().getId()
                    + "/choices/"
                    + fixture.rejectedChoice().getId()
                    + "/decision")
                .with(
                    staffJwt()
                        .jwt(
                            token ->
                                token
                                    .subject(actor.toString())
                                    .claim(
                                        "realm_access",
                                        Map.of("roles", List.of("admissions-officer")))))
                .contentType("application/json")
                .content("{\"decision\":\"REJECT\",\"reason\":\"" + REASON + "\"}"))
        .andExpect(status().isOk());
    entityManager.flush();

    assertThat(fixture.rejectedChoice().getChoiceStatus())
        .isEqualTo(ProgrammeChoiceStatus.REJECTED);
    assertThat(fixture.lowerChoice().getChoiceStatus())
        .isEqualTo(ProgrammeChoiceStatus.UNDER_ACADEMIC_REVIEW);
    assertThat(
            workItems
                .list(null, null, null, null, null, null, null, 0, 10, previousFaculty)
                .totalElements())
        .isZero();
    assertThat(
            workItems.list(null, null, null, null, null, null, null, 0, 10, nextFaculty).content())
        .singleElement()
        .satisfies(row -> assertThat(row.programmeCode()).isEqualTo("LOWER"));
    assertThatThrownBy(
            () -> workItems.requireReadableCase(fixture.application().getId(), previousFaculty))
        .isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
  }

  @Test
  void everyPreferenceIsOpenAtOnceAndTheLastRejectionEndsSelection() throws Exception {
    var applicant = application(false, 3);
    var preferences = new java.util.ArrayList<ApplicationProgrammeChoice>();
    for (int rank = 1; rank <= 3; rank++) {
      var programme = UUID.randomUUID();
      var choice =
          new ApplicationProgrammeChoice(
              applicant,
              new ProgrammeSelectionSnapshot(
                  programme,
                  UUID.randomUUID(),
                  "CS" + rank,
                  "Computing " + rank,
                  "BSc",
                  unit,
                  "Science",
                  "2026"),
              rank);
      entityManager.persist(choice);
      preferences.add(choice);
      when(academicSetup.getProgrammeHierarchy(programme))
          .thenReturn(hierarchy(programme, unit, "CS"));
    }
    entityManager.flush();
    applicant.submit(REASON);
    applicant.moveToUnderReview(actor, REASON);
    entityManager.flush();
    workflow.advance(applicant.getId(), actor);
    var staff = academicProfile(actor, unit);
    when(coreIdentity.syncCurrentUser(any())).thenReturn(staff);
    assertThat(preferences)
        .allMatch(c -> c.getChoiceStatus() == ProgrammeChoiceStatus.UNDER_ACADEMIC_REVIEW);
    assertThat(selectionSheet.choices(staff, null, null, null))
        .extracting(FacultySelectionSheet.ChoiceOption::value)
        .containsExactly(1, 2, 3);
    assertThat(selectionSheet.choices(staff, null, preferences.get(1).getProgrammeId(), null))
        .singleElement()
        .satisfies(
            option -> {
              assertThat(option.label()).isEqualTo("Choice 2");
              assertThat(option.applications()).isEqualTo(1);
            });
    assertThat(selectionSheet.choices(staff, null, null, UUID.randomUUID())).isEmpty();
    http.perform(get("/api/admissions/work-items/selection/choices").with(staffJwt()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].label").value("Choice 1"));
    assertThat(
            workItems
                .list(
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    0,
                    10,
                    staff,
                    Map.of("selection", "true", "choiceRanks", "2,3"))
                .totalElements())
        .isEqualTo(1);
    assertThatThrownBy(
            () ->
                workItems.list(
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    0,
                    10,
                    staff,
                    Map.of("selection", "true", "choiceRanks", "first")))
        .isInstanceOf(IllegalArgumentException.class);
    http.perform(
            post("/api/admissions/work-items/selection/pdf")
                .with(staffJwt())
                .param("programmeId", preferences.get(0).getProgrammeId().toString())
                .param("choiceRanks", "1"))
        .andExpect(status().isOk())
        .andExpect(
            header()
                .string(
                    "Content-Disposition",
                    org.hamcrest.Matchers.containsString("Faculty selection - CS1 Computing 1")))
        .andExpect(
            header()
                .string(
                    "Content-Disposition", org.hamcrest.Matchers.containsString("Choice 1.pdf")));
    http.perform(
            post("/api/admissions/work-items/selection/pdf")
                .with(staffJwt())
                .param("programmeId", preferences.get(0).getProgrammeId().toString())
                .param("choiceRanks", "2"))
        .andExpect(status().isBadRequest());
    for (var extension : List.of("csv", "xlsx")) {
      var file =
          http.perform(
                  post("/api/admissions/work-items/selection/" + extension)
                      .with(staffJwt())
                      .param("choiceRanks", "1"))
              .andExpect(status().isOk())
              .andExpect(
                  header()
                      .string(
                          "Content-Disposition",
                          org.hamcrest.Matchers.containsString("Choice 1." + extension)))
              .andReturn()
              .getResponse();
      if (extension.equals("csv"))
        assertThat(file.getContentAsString())
            .contains("Computing 1")
            .doesNotContain("Computing 2", "Reviewed by", "Selected by", "Signature");
      else
        try (var workbook =
            new org.apache.poi.xssf.usermodel.XSSFWorkbook(
                new java.io.ByteArrayInputStream(file.getContentAsByteArray()))) {
          var sheet = workbook.getSheetAt(0);
          int firstRecord = sheet.getPaneInformation().getHorizontalSplitPosition();
          assertThat(sheet.getCTWorksheet().getAutoFilter().getRef())
              .endsWith(":I" + (firstRecord + 1));
          assertThat(sheet.getRow(firstRecord + 2).getCell(3).toString()).isEqualTo("Signature");
          assertThat(sheet.getRow(firstRecord + 3).getCell(0).toString()).isEqualTo("Reviewed by");
          assertThat(sheet.getRow(firstRecord + 4).getCell(0).toString()).isEqualTo("Selected by");
        }
    }
    // ADR-0035: rank is advisory, so the programmes are decided out of order.
    for (var choice : List.of(preferences.get(2), preferences.get(0), preferences.get(1))) {
      var rank = choice.getChoiceRank();
      var list = workItems.list(null, null, null, null, null, null, null, 0, 10, staff);
      assertThat(list.totalElements()).isEqualTo(1);
      var content =
          http.perform(
                  post("/api/admissions/work-items/selection/pdf")
                      .with(staffJwt())
                      .param("programmeId", choice.getProgrammeId().toString()))
              .andExpect(status().isOk())
              .andReturn()
              .getResponse()
              .getContentAsByteArray();
      try (var pdf = org.apache.pdfbox.Loader.loadPDF(content)) {
        var text = new org.apache.pdfbox.text.PDFTextStripper().getText(pdf);
        assertThat(text).contains("Computing " + rank);
      }
      workflow.recommend(applicant.getId(), choice.getId(), "RECOMMEND_REJECT", REASON, staff);
      workflow.decide(applicant.getId(), choice.getId(), "REJECT", REASON, admissionsProfile());
      entityManager.flush();
      when(coreIdentity.syncCurrentUser(any())).thenReturn(admissionsProfile());
      http.perform(
              get("/api/admissions/work-items/outcomes")
                  .with(staffJwt())
                  .param("programmeId", choice.getProgrammeId().toString())
                  .param("outcome", "REJECTED"))
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.totalElements").value(1))
          .andExpect(jsonPath("$.content[0].programmeCode").value("CS" + rank));
      if (rank != 2) {
        assertThat(applicant.getStatus()).isEqualTo(ApplicationStatus.UNDER_ACADEMIC_REVIEW);
        http.perform(get("/api/admissions/work-items/outcomes").with(staffJwt()))
            .andExpect(jsonPath("$.totalElements").value(0));
      }
      when(coreIdentity.syncCurrentUser(any())).thenReturn(staff);
    }
    when(coreIdentity.syncCurrentUser(any())).thenReturn(admissionsProfile());
    http.perform(
            get("/api/admissions/work-items/outcomes")
                .with(staffJwt())
                .param("outcome", "REJECTED"))
        .andExpect(jsonPath("$.totalElements").value(1))
        .andExpect(
            jsonPath("$.content[0].programmeName")
                .value(org.hamcrest.Matchers.containsString("Computing 2")));
    assertThat(applicant.getStatus()).isEqualTo(ApplicationStatus.REJECTED);
    assertThat(workItems.list(null, null, null, null, null, null, null, 0, 10, staff).content())
        .isEmpty();
  }

  @Test
  void lastRejectionEndsSelectionWithoutAddingAnUnrequestedProgramme() {
    RejectionFixture fixture = recommendedRejection(false);
    workflow.decide(
        fixture.application().getId(),
        fixture.rejectedChoice().getId(),
        "REJECT",
        REASON,
        admissionsProfile());
    assertThat(fixture.application().getStatus()).isEqualTo(ApplicationStatus.REJECTED);
    assertThat(choices.findAllByApplicationIdOrderByChoiceRankAsc(fixture.application().getId()))
        .hasSize(1);
    assertThat(
            reassignmentEvents.findAllByApplicationIdOrderByRoutedAtAsc(
                fixture.application().getId()))
        .isEmpty();
  }

  @Test
  @Transactional(propagation = Propagation.NOT_SUPPORTED)
  void generalCapacityLockSerializesConcurrentReassignmentSearches() throws Exception {
    UUID intakeId = UUID.randomUUID();
    TransactionTemplate transactions = new TransactionTemplate(transactionManager);
    transactions.executeWithoutResult(
        status ->
            entityManager.persist(
                new AdmissionQuota(
                    intakeId, UUID.randomUUID(), "LOCK", "Lock test programme", "GENERAL", 1, 0)));
    CountDownLatch firstLockAcquired = new CountDownLatch(1);
    CountDownLatch releaseFirstLock = new CountDownLatch(1);
    CountDownLatch secondAttemptStarted = new CountDownLatch(1);
    try (var executor = Executors.newFixedThreadPool(2)) {
      var first =
          executor.submit(
              () ->
                  transactions.execute(
                      status -> {
                        admissionQuotas.lockGeneralCapacityByIntakeId(intakeId);
                        firstLockAcquired.countDown();
                        try {
                          assertThat(releaseFirstLock.await(5, TimeUnit.SECONDS)).isTrue();
                        } catch (InterruptedException exception) {
                          Thread.currentThread().interrupt();
                          throw new IllegalStateException(exception);
                        }
                        return true;
                      }));
      assertThat(firstLockAcquired.await(5, TimeUnit.SECONDS)).isTrue();
      var second =
          executor.submit(
              () -> {
                secondAttemptStarted.countDown();
                return transactions.execute(
                    status -> !admissionQuotas.lockGeneralCapacityByIntakeId(intakeId).isEmpty());
              });
      assertThat(secondAttemptStarted.await(5, TimeUnit.SECONDS)).isTrue();
      Thread.sleep(150);
      assertThat(second).isNotDone();
      releaseFirstLock.countDown();
      assertThat(first.get(5, TimeUnit.SECONDS)).isTrue();
      assertThat(second.get(5, TimeUnit.SECONDS)).isTrue();
    }
  }

  @Test
  void claimedCancelledCompletedAndOutOfUnitTasksDoNotLeakIntoTheAcademicQueue() {
    var ownClaim = academicReview(unit);
    ownClaim.claim(actor, Instant.now(), ownClaim.getVersion());
    academicReview(unit).claim(UUID.randomUUID(), Instant.now(), 0);
    academicReview(unit).cancel(Instant.now());
    var complete = academicReview(unit);
    complete.claim(actor, Instant.now(), 0);
    complete.markRecommended(actor, 0);
    complete.complete(Instant.now());
    academicReview(UUID.randomUUID());
    assertThat(queue(academicProfile(actor, unit))).containsExactly(ownClaim.getApplication());
  }

  @Test
  void admissionsReceivesSubmittedApplicationsButNotDraftsOrWorkStillWithAcademicStaff() {
    var submitted = application(true);
    application(false);
    academicReview(unit);
    assertThat(queue(admissionsProfile())).containsExactly(submitted);
  }

  @Test
  void missingInactiveUnscopedAndUnpermittedProfilesFailClosed() {
    academicReview(unit);
    application(true);
    var active = academicProfile(actor, unit);
    assertThat(queue(null)).isEmpty();
    assertThat(queue(new CoreCurrentUserProfile(null, null))).isEmpty();
    assertThat(
            queue(
                new CoreCurrentUserProfile(
                    new CoreUserSummary(
                        null, null, "staff", "staff@example.test", "Staff", "ACTIVE"),
                    active.roleAssignments(),
                    List.of(),
                    active.effectivePermissionCodes(),
                    true)))
        .isEmpty();
    assertThat(
            queue(
                new CoreCurrentUserProfile(
                    new CoreUserSummary(
                        actor, null, "staff", "staff@example.test", "Staff", "DISABLED"),
                    active.roleAssignments(),
                    List.of(),
                    active.effectivePermissionCodes(),
                    true)))
        .isEmpty();
    assertThat(queue(new CoreCurrentUserProfile(active.user(), null, List.of(), null, true)))
        .isEmpty();
    assertThat(
            queue(
                new CoreCurrentUserProfile(
                    active.user(), List.of(), List.of(), active.effectivePermissionCodes(), true)))
        .isEmpty();
    assertThat(
            queue(
                new CoreCurrentUserProfile(
                    active.user(),
                    List.of(
                        new CoreRoleAssignmentSummary(
                            UUID.randomUUID(),
                            UUID.randomUUID(),
                            "ADMISSIONS_OFFICER",
                            "Officer",
                            unit)),
                    List.of(),
                    active.effectivePermissionCodes(),
                    true)))
        .isEmpty();
    assertThat(queue(academicProfile(actor, null))).isEmpty();
  }

  @Autowired AdmissionsProgrammeAssignmentService programmeAssignments;

  @Test
  void everyProgrammeIsReviewedAtOnceAndAssignmentReversalAndAdmissionFollowADR0034()
      throws Exception {
    UUID otherUnit = UUID.randomUUID();
    UUID assignedUnit = UUID.randomUUID();
    Application application = application(false, 3);
    ApplicationProgrammeChoice own = programmeChoice(application, 1, "OWN", unit);
    ApplicationProgrammeChoice other = programmeChoice(application, 2, "OTHER", otherUnit);
    for (var choice : List.of(own, other))
      when(academicSetup.getProgrammeHierarchy(choice.getProgrammeId()))
          .thenReturn(
              hierarchy(
                  choice.getProgrammeId(),
                  choice.getOwningAcademicUnitId(),
                  choice.getProgrammeCode()));
    entityManager.flush();
    application.submit(REASON);
    application.moveToUnderReview(actor, REASON);
    entityManager.flush();
    workflow.advance(application.getId(), actor);
    entityManager.flush();

    assertThat(own.getChoiceStatus()).isEqualTo(ProgrammeChoiceStatus.UNDER_ACADEMIC_REVIEW);
    assertThat(other.getChoiceStatus()).isEqualTo(ProgrammeChoiceStatus.UNDER_ACADEMIC_REVIEW);
    var ownFaculty = academicProfile(actor, unit);
    assertThat(
            workItems.list(null, null, null, null, null, null, null, 0, 10, ownFaculty).content())
        .singleElement()
        .satisfies(row -> assertThat(row.applicationId()).isEqualTo(application.getId()));
    var facultyCase = workItems.get(application.getId(), ownFaculty);
    assertThat(facultyCase.programmeReviews())
        .extracting(
            AdmissionsWorkItemViews.ProgrammeReviewView::programmeCode,
            AdmissionsWorkItemViews.ProgrammeReviewView::inScope)
        .containsExactly(
            org.assertj.core.groups.Tuple.tuple("OWN", true),
            org.assertj.core.groups.Tuple.tuple("OTHER", false));
    assertThat(facultyCase.programmeReviews().get(0).actions())
        .containsExactly("RECORD_ACADEMIC_RECOMMENDATION");
    assertThat(facultyCase.programmeReviews().get(1).actions()).isEmpty();
    assertThatThrownBy(
            () ->
                workflow.recommend(
                    application.getId(), other.getId(), "RECOMMEND_ADMIT", REASON, ownFaculty))
        .isInstanceOf(org.springframework.security.access.AccessDeniedException.class);

    UUID assignedProgramme = stubAssignedProgramme(assignedUnit, "ASSIGNED");
    when(coreIdentity.syncCurrentUser(any())).thenReturn(admissionsProfile());
    String url = "/api/admissions/applications/" + application.getId() + "/programme-assignment";
    String body = "{\"programmeId\":\"" + assignedProgramme + "\",\"reason\":\"" + REASON + "\"}";
    var assigner =
        new CoreCurrentUserProfile(
            admissionsProfile().user(),
            List.of(),
            List.of(),
            List.of("ADMISSIONS_APPLICATION_REVIEW", "ADMISSIONS_PROGRAMME_ASSIGN"),
            true);
    assertThat(workItems.get(application.getId(), assigner).availableActions())
        .contains("ASSIGN_PROGRAMME");
    assertThat(
            interactive
                .programmes(null, Map.of("applicationId", application.getId().toString()), true)
                .items())
        .isEmpty();
    http.perform(post(url).with(staffJwt()).contentType("application/json").content(body))
        .andExpect(status().isForbidden());
    http.perform(
            post(url)
                .with(
                    jwt()
                        .authorities(
                            new SimpleGrantedAuthority("PERM_ADMISSIONS_PROGRAMME_ASSIGN")))
                .contentType("application/json")
                .content(body))
        .andExpect(status().isOk());
    entityManager.flush();

    var current = choices.findAllByApplicationIdOrderByChoiceRankAsc(application.getId());
    assertThat(current)
        .extracting(ApplicationProgrammeChoice::getChoiceStatus)
        .containsOnly(ProgrammeChoiceStatus.UNDER_ACADEMIC_REVIEW)
        .hasSize(3);
    ApplicationProgrammeChoice assigned = current.get(2);
    assertThat(assigned.getChoiceSource()).isEqualTo(ProgrammeChoiceSource.ADMISSIONS_REASSIGNMENT);
    assertThat(
            reassignmentEvents
                .findAllByApplicationIdOrderByRoutedAtAsc(application.getId())
                .getFirst()
                .getOutcome())
        .isEqualTo(ProgrammeReassignmentOutcome.ADMISSIONS_ASSIGNMENT);
    assertThat(
            workItems
                .list(
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    0,
                    10,
                    academicProfile(actor, assignedUnit))
                .totalElements())
        .isEqualTo(1);

    workflow.recommend(application.getId(), own.getId(), "RECOMMEND_REJECT", REASON, ownFaculty);
    workflow.decide(application.getId(), own.getId(), "REJECT", REASON, admissionsProfile());
    entityManager.flush();
    assertThat(own.getChoiceStatus()).isEqualTo(ProgrammeChoiceStatus.REJECTED);
    assertThat(application.getStatus()).isEqualTo(ApplicationStatus.UNDER_ACADEMIC_REVIEW);
    assertThat(
            workItems.list(null, null, null, null, null, null, null, 0, 10, ownFaculty).content())
        .isEmpty();

    String reversal =
        "/api/admissions/applications/"
            + application.getId()
            + "/choices/"
            + own.getId()
            + "/rejection-reversal";
    String reversalBody = "{\"reason\":\"Senate upheld the applicant appeal.\"}";
    http.perform(
            post(reversal).with(staffJwt()).contentType("application/json").content(reversalBody))
        .andExpect(status().isForbidden());
    var reverser =
        new CoreCurrentUserProfile(
            admissionsProfile().user(),
            List.of(),
            List.of(),
            List.of("ADMISSIONS_APPLICATION_REVIEW", "ADMISSIONS_DECISION_REVERSE"),
            true);
    assertThat(
            workItems.get(application.getId(), reverser).programmeReviews().stream()
                .filter(programme -> programme.programmeChoiceId().equals(own.getId()))
                .findFirst()
                .orElseThrow()
                .actions())
        .containsExactly("REVERSE_PROGRAMME_REJECTION");
    http.perform(
            post(reversal)
                .with(
                    jwt()
                        .authorities(
                            new SimpleGrantedAuthority("PERM_ADMISSIONS_DECISION_REVERSE")))
                .contentType("application/json")
                .content(reversalBody))
        .andExpect(status().isOk());
    entityManager.flush();
    entityManager.clear();

    var reopened = choices.findById(own.getId()).orElseThrow();
    assertThat(reopened.getChoiceStatus()).isEqualTo(ProgrammeChoiceStatus.UNDER_ACADEMIC_REVIEW);
    assertThat(
            reassignmentEvents
                .findAllByApplicationIdOrderByRoutedAtAsc(application.getId())
                .getLast()
                .getOutcome())
        .isEqualTo(ProgrammeReassignmentOutcome.REJECTION_REVERSED);
    assertThat(
            usageDatabase
                .sql(
                    "select count(*) from programme_choice_decisions where programme_choice_id=?"
                        + " and deleted_at is not null")
                .param(own.getId())
                .query(Long.class)
                .single())
        .isEqualTo(1);
    assertThat(
            workItems.list(null, null, null, null, null, null, null, 0, 10, ownFaculty).content())
        .hasSize(1);

    workflow.recommend(application.getId(), own.getId(), "RECOMMEND_ADMIT", REASON, ownFaculty);
    workflow.decide(application.getId(), own.getId(), "ADMIT", REASON, admissionsProfile());
    entityManager.flush();
    entityManager.clear();
    assertThat(choices.findAllByApplicationIdOrderByChoiceRankAsc(application.getId()))
        .extracting(
            ApplicationProgrammeChoice::getProgrammeCode,
            ApplicationProgrammeChoice::getChoiceStatus)
        .containsExactly(
            org.assertj.core.groups.Tuple.tuple("OWN", ProgrammeChoiceStatus.ADMITTED),
            org.assertj.core.groups.Tuple.tuple("OTHER", ProgrammeChoiceStatus.REJECTED),
            org.assertj.core.groups.Tuple.tuple("ASSIGNED", ProgrammeChoiceStatus.REJECTED));
    assertThat(applications.findById(application.getId()).orElseThrow().getStatus())
        .isEqualTo(ApplicationStatus.ADMITTED);
    assertThatThrownBy(
            () ->
                workflow.reverseRejection(
                    application.getId(), other.getId(), "Reopen after admission", actor))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("offer exists");
  }

  @Test
  void theTriggerRefusesReopeningWhileTheRejectionDecisionIsActive() {
    RejectionFixture fixture = recommendedRejection(false);
    Application rejectedCase = fixture.application();
    when(academicSetup.getProgrammeHierarchy(fixture.rejectedChoice().getProgrammeId()))
        .thenReturn(hierarchy(fixture.rejectedChoice().getProgrammeId(), unit, "FIRST"));
    workflow.decide(
        rejectedCase.getId(),
        fixture.rejectedChoice().getId(),
        "REJECT",
        REASON,
        admissionsProfile());
    entityManager.flush();
    assertThat(rejectedCase.getStatus()).isEqualTo(ApplicationStatus.REJECTED);
    assertThatThrownBy(
            () ->
                usageDatabase
                    .sql(
                        "update application_programme_choices set"
                            + " choice_status='UNDER_ACADEMIC_REVIEW' where id=?")
                    .param(fixture.rejectedChoice().getId())
                    .update())
        .hasStackTraceContaining("Invalid programme choice transition");
  }

  @Test
  void reversalReopensAFinallyRejectedApplication() throws Exception {
    RejectionFixture fixture = recommendedRejection(false);
    Application rejectedCase = fixture.application();
    when(academicSetup.getProgrammeHierarchy(fixture.rejectedChoice().getProgrammeId()))
        .thenReturn(hierarchy(fixture.rejectedChoice().getProgrammeId(), unit, "FIRST"));
    workflow.decide(
        rejectedCase.getId(),
        fixture.rejectedChoice().getId(),
        "REJECT",
        REASON,
        admissionsProfile());
    entityManager.flush();

    workflow.reverseRejection(
        rejectedCase.getId(), fixture.rejectedChoice().getId(), "Appeal upheld by Senate.", actor);
    entityManager.flush();

    when(coreIdentity.syncCurrentUser(any())).thenReturn(admissionsProfile());
    http.perform(
            get("/api/admissions/work-items/outcomes")
                .with(staffJwt())
                .param("programmeId", fixture.rejectedChoice().getProgrammeId().toString())
                .param("outcome", "REJECTED"))
        .andExpect(jsonPath("$.totalElements").value(0));
    assertThat(rejectedCase.getStatus()).isEqualTo(ApplicationStatus.UNDER_ACADEMIC_REVIEW);
    assertThat(fixture.rejectedChoice().getChoiceStatus())
        .isEqualTo(ProgrammeChoiceStatus.UNDER_ACADEMIC_REVIEW);
    assertThat(
            workItems
                .list(null, null, null, null, null, null, null, 0, 10, academicProfile(actor, unit))
                .totalElements())
        .isEqualTo(1);
    assertThatThrownBy(
            () ->
                workflow.reverseRejection(
                    rejectedCase.getId(), fixture.rejectedChoice().getId(), "Twice over", actor))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void assignmentBeforeVerificationWaitsAndThenOpensWithThePreferences() {
    Application application = application(false, 2);
    ApplicationProgrammeChoice preference = programmeChoice(application, 1, "PREF", unit);
    when(academicSetup.getProgrammeHierarchy(preference.getProgrammeId()))
        .thenReturn(hierarchy(preference.getProgrammeId(), unit, "PREF"));
    entityManager.flush();
    application.submit(REASON);
    entityManager.flush();
    UUID assignedProgramme = stubAssignedProgramme(unit, "EARLY");

    var result =
        programmeAssignments.assign(application.getId(), assignedProgramme, null, REASON, actor);
    entityManager.flush();

    assertThat(result.facultySelectionOpened()).isFalse();
    assertThat(preference.getChoiceStatus()).isEqualTo(ProgrammeChoiceStatus.ELIGIBLE);
    var assigned = choices.findById(result.programmeChoiceId()).orElseThrow();
    assertThat(assigned.getChoiceStatus()).isEqualTo(ProgrammeChoiceStatus.PENDING);

    application.moveToUnderReview(actor, REASON);
    entityManager.flush();
    workflow.advance(application.getId(), actor);
    entityManager.flush();
    assertThat(assigned.getChoiceStatus()).isEqualTo(ProgrammeChoiceStatus.UNDER_ACADEMIC_REVIEW);
    assertThat(preference.getChoiceStatus()).isEqualTo(ProgrammeChoiceStatus.UNDER_ACADEMIC_REVIEW);
    assertThat(application.getStatus()).isEqualTo(ApplicationStatus.UNDER_ACADEMIC_REVIEW);
  }

  /** Stands in for the workspace snapshot check (mocked here) by persisting the real row. */
  private UUID stubAssignedProgramme(UUID owningUnit, String code) {
    UUID programmeId = UUID.randomUUID();
    when(academicSetup.getProgrammeHierarchy(programmeId))
        .thenReturn(hierarchy(programmeId, owningUnit, code));
    when(workspace.appendAssignedProgramme(
            any(),
            org.mockito.ArgumentMatchers.argThat(
                selection -> selection != null && programmeId.equals(selection.programmeId())),
            org.mockito.ArgumentMatchers.anyInt()))
        .thenAnswer(
            invocation -> {
              ApplicationProgrammeChoice choice =
                  ApplicationProgrammeChoice.admissionsReassignment(
                      invocation.getArgument(0),
                      new ProgrammeSelectionSnapshot(
                          programmeId,
                          UUID.randomUUID(),
                          code,
                          code + " Programme",
                          "BSc " + code,
                          owningUnit,
                          code + " Unit",
                          "2026"),
                      invocation.getArgument(2));
              return choices.saveAndFlush(choice);
            });
    return programmeId;
  }

  private List<Application> queue(CoreCurrentUserProfile profile) {
    entityManager.flush();
    return applications
        .findAll(
            AdmissionsWorkflowTaskScope.forProfile(profile), PageRequest.of(0, 100, Sort.by("id")))
        .getContent();
  }

  private CoreCurrentUserProfile academicProfile(UUID userId, UUID academicUnitId) {
    return new CoreCurrentUserProfile(
        new CoreUserSummary(
            userId, userId, "academic", "academic@example.test", "Academic Staff", "ACTIVE"),
        List.of(
            new CoreRoleAssignmentSummary(
                UUID.randomUUID(),
                UUID.randomUUID(),
                "ACADEMIC_UNIT_STAFF",
                "Academic Unit Staff",
                academicUnitId)),
        List.of(),
        List.of("ADMISSIONS_ACADEMIC_UNIT_RECOMMEND"),
        true);
  }

  private CoreCurrentUserProfile administratorProfile() {
    return new CoreCurrentUserProfile(
        admissionsProfile().user(), List.of(), List.of("system-admin"), List.of(), true);
  }

  private CoreCurrentUserProfile admissionsProfile() {
    return new CoreCurrentUserProfile(
        academicProfile(actor, unit).user(),
        List.of(),
        List.of(),
        List.of("ADMISSIONS_APPLICATION_REVIEW", "ADMISSIONS_DECISION_MAKE"),
        true);
  }

  private Application application(boolean submitted) {
    return application(submitted, 3);
  }

  private Application application(boolean submitted, int maximumProgrammeChoices) {
    return application(submitted, maximumProgrammeChoices, false);
  }

  private Application application(
      boolean submitted, int maximumProgrammeChoices, boolean researchOnly) {
    String reference = "TASK" + UUID.randomUUID().toString().replace("-", "");
    Applicant applicant =
        new Applicant(
            UUID.randomUUID(),
            reference,
            "LOCAL",
            "Task",
            "Applicant",
            reference + "@example.test");
    entityManager.persist(applicant);
    ApplicationType type = new ApplicationType(reference, "Task application", false, false);
    type.setResearchOnly(researchOnly);
    entityManager.persist(type);
    Application application =
        new Application(
            UUID.randomUUID(),
            "TASK26",
            "Task test intake",
            LocalDate.of(2026, 1, 1),
            LocalDate.of(2026, 12, 31),
            maximumProgrammeChoices,
            applicant,
            type,
            reference,
            false);
    if (submitted) application.submit(REASON);
    entityManager.persist(application);
    return application;
  }

  private AcademicReview academicReview(UUID recommendationUnit) {
    Application application = application(false);
    ApplicationProgrammeChoice choice =
        new ApplicationProgrammeChoice(
            application,
            new ProgrammeSelectionSnapshot(
                UUID.randomUUID(),
                UUID.randomUUID(),
                "TASK",
                "Task programme",
                "BSc",
                unit,
                "Task unit",
                "2026"),
            1);
    choice.recordEvaluation(EvaluationStatus.ELIGIBLE, REASON);
    entityManager.persist(choice);
    entityManager.flush();
    application.submit(REASON);
    application.moveToUnderReview(actor, REASON);
    application.applyEvaluationOutcome(true, true, REASON);
    application.enterAcademicReview(REASON);
    choice.enterAcademicReview();
    AcademicReview review =
        new AcademicReview(
            application,
            choice,
            unit,
            "TASK",
            "Task unit",
            recommendationUnit,
            "TASK",
            "Task review unit",
            "[]");
    entityManager.persist(review);
    return review;
  }

  private RejectionFixture recommendedRejection(boolean includeLowerChoice) {
    Application application = application(false, includeLowerChoice ? 3 : 1);
    ApplicationProgrammeChoice rejected = programmeChoice(application, 1, "FIRST", unit);
    ApplicationProgrammeChoice lower =
        includeLowerChoice ? programmeChoice(application, 2, "LOWER", UUID.randomUUID()) : null;
    entityManager.flush();
    application.submit(REASON);
    application.moveToUnderReview(actor, REASON);
    application.applyEvaluationOutcome(true, true, REASON);
    application.enterAcademicReview(REASON);
    rejected.enterAcademicReview();
    AcademicReview currentReview = review(application, rejected, unit);
    currentReview.claim(actor, Instant.parse("2026-08-20T10:00:00Z"), 0);
    AcademicRecommendation recommendation =
        new AcademicRecommendation(
            currentReview,
            1,
            RecommendationOutcome.RECOMMEND_REJECT,
            REASON,
            actor,
            Instant.parse("2026-08-20T10:01:00Z"));
    entityManager.persist(recommendation);
    currentReview.markRecommended(actor, currentReview.getVersion());
    if (lower != null)
      when(academicSetup.getProgrammeHierarchy(lower.getProgrammeId()))
          .thenReturn(hierarchy(lower.getProgrammeId(), lower.getOwningAcademicUnitId(), "LOWER"));
    return new RejectionFixture(application, rejected, lower);
  }

  private ApplicationProgrammeChoice programmeChoice(
      Application application, int rank, String code, UUID owningUnitId) {
    ApplicationProgrammeChoice choice =
        new ApplicationProgrammeChoice(
            application,
            new ProgrammeSelectionSnapshot(
                UUID.randomUUID(),
                UUID.randomUUID(),
                code,
                code + " Programme",
                "BSc " + code,
                owningUnitId,
                code + " Unit",
                "2026"),
            rank);
    choice.recordEvaluation(EvaluationStatus.ELIGIBLE, REASON);
    entityManager.persist(choice);
    return choice;
  }

  private AcademicReview review(
      Application application, ApplicationProgrammeChoice choice, UUID recommendationUnit) {
    AcademicReview review =
        new AcademicReview(
            application,
            choice,
            choice.getOwningAcademicUnitId(),
            choice.getProgrammeCode(),
            choice.getOwningAcademicUnitName(),
            recommendationUnit,
            choice.getProgrammeCode(),
            choice.getOwningAcademicUnitName(),
            "[]");
    entityManager.persist(review);
    return review;
  }

  private ProgrammeHierarchyResolution hierarchy(UUID programmeId, UUID ownerId, String code) {
    AcademicUnitHierarchyNode owner =
        new AcademicUnitHierarchyNode(
            ownerId,
            UUID.randomUUID(),
            "FACULTY",
            null,
            code,
            code + " Unit",
            "ACTIVE",
            null,
            null,
            0);
    return new ProgrammeHierarchyResolution(
        programmeId, code, code + " Programme", owner, owner, List.of(owner));
  }

  private record RejectionFixture(
      Application application,
      ApplicationProgrammeChoice rejectedChoice,
      ApplicationProgrammeChoice lowerChoice) {}

  /**
   * ADR-0023: MockMvc's jwt() bypasses the token converter, so the caller's permissions are set
   * here as the converter would from Core.
   */
  private static org.springframework.security.test.web.servlet.request
          .SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor
      staffJwt() {
    return jwt()
        .authorities(
            new SimpleGrantedAuthority("ROLE_admissions-officer"),
            new SimpleGrantedAuthority("PERM_ADMISSIONS_APPLICATION_REVIEW"),
            new SimpleGrantedAuthority("PERM_ADMISSIONS_ACADEMIC_UNIT_RECOMMEND"),
            new SimpleGrantedAuthority("PERM_ADMISSIONS_DECISION_MAKE"),
            new SimpleGrantedAuthority("PERM_ADMISSIONS_ELIGIBILITY_REVIEW"));
  }
}
