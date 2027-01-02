package zw.ac.uz.emhare.coreidentity.workflow;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import zw.ac.uz.emhare.coreidentity.api.controller.CoreAccessRegisterController;
import zw.ac.uz.emhare.coreidentity.api.controller.CoreEventRegisterController;
import zw.ac.uz.emhare.coreidentity.audit.CoreEventRegister;
import zw.ac.uz.emhare.coreidentity.rbac.domain.model.*;
import zw.ac.uz.emhare.coreidentity.workflow.domain.model.*;
import zw.ac.uz.emhare.coreidentity.workflow.infrastructure.persistence.WorkflowTaskRepository;

/** PostgreSQL execution of the assigned-task query, including null due dates. @author Tinashe K */
@Testcontainers
@Transactional
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@SpringBootTest(
    properties = {
      "eureka.client.enabled=false",
      "spring.rabbitmq.listener.simple.auto-startup=false",
      "emhare.messaging.integration-enabled=false",
      "emhare.identity-provisioning.keycloak.client-secret=isolated-test-secret"
    })
class WorkflowQueuePostgresqlTest {
  @Container
  static final PostgreSQLContainer POSTGRES =
      new PostgreSQLContainer(DockerImageName.parse("postgres:18-alpine"))
          .withDatabaseName("emhare_core_identity")
          .withUsername("emhare_service")
          .withPassword("emhare_test_password");

  @DynamicPropertySource
  static void database(DynamicPropertyRegistry registry) {
    Flyway.configure()
        .dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
        .locations("classpath:db/migration")
        .load()
        .migrate();
    registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
    registry.add("spring.datasource.username", POSTGRES::getUsername);
    registry.add("spring.datasource.password", POSTGRES::getPassword);
  }

  @Autowired WorkflowTaskRepository tasks;
  @Autowired WorkflowService workflowService;
  @Autowired zw.ac.uz.emhare.common.persistence.RegisterReader reader;
  @Autowired zw.ac.uz.emhare.coreidentity.rbac.CoreAccessRegister access;
  @Autowired EntityManager entityManager;
  private static final Instant NOW = Instant.parse("2026-08-30T10:00:00Z");

  @Autowired org.springframework.jdbc.core.simple.JdbcClient usageDatabase;

  @Test
  void profileSessionsRequireAnExactUserAndExcludeOtherAccountsBeforePaging() throws Exception {
    var mvc =
        MockMvcBuilders.standaloneSetup(
                new CoreEventRegisterController(new CoreEventRegister(reader)))
            .build();
    var first = new PlatformUser(UUID.randomUUID(), "first", "first@example.test", "First");
    var second = new PlatformUser(UUID.randomUUID(), "second", "second@example.test", "Second");
    entityManager.persist(first);
    entityManager.persist(second);
    for (var user : List.of(first, second)) {
      for (var outcome : LoginOutcome.values()) {
        entityManager.persist(
            new LoginEvent(
                user,
                user.getKeycloakUserId(),
                "shared",
                "shared@example.test",
                user == first ? "192.0.2.1" : "192.0.2.2",
                "Firefox/123",
                UUID.randomUUID().toString(),
                outcome));
      }
    }
    entityManager.flush();
    var path = "/api/core/registers/userLoginEvents";
    mvc.perform(get(path)).andExpect(status().isBadRequest());
    mvc.perform(get(path).param("userId", "invalid")).andExpect(status().isBadRequest());
    mvc.perform(
            get(path)
                .param("userId", first.getId().toString())
                .param("size", "1")
                .param("page", "1")
                .param("sort", "outcome")
                .param("direction", "asc"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.totalElements").value(2))
        .andExpect(jsonPath("$.items[0].outcome").value("SUCCESS"))
        .andExpect(jsonPath("$.items[0].ipAddress").value("192.0.2.1"))
        .andExpect(jsonPath("$.items[0].userAgent").value("Firefox/123"))
        .andExpect(jsonPath("$.items[0].identitySessionId").doesNotExist());
    mvc.perform(
            get(path)
                .param("userId", second.getId().toString())
                .param("filter.outcome", "FAILURE")
                .param("search", "Firefox"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.totalElements").value(1))
        .andExpect(jsonPath("$.items[0].ipAddress").value("192.0.2.2"));
  }

  @Test
  void standardReferenceCategoriesAreIndependentOfCustomCollections() {
    entityManager.persist(new LookupSet("CUSTOM", "Custom", "Private"));
    entityManager.flush();
    var categories = access.lookupSets(Map.of("standard", "true", "size", "7"));
    assertThat(categories.totalElements()).isEqualTo(7);
    assertThat(categories.items())
        .extracting("code")
        .containsExactlyInAnyOrder(
            "APPLICANT_CATEGORIES",
            "DISABILITY_STATUSES",
            "DOCUMENT_TYPES",
            "GENDERS",
            "MARITAL_STATUSES",
            "NEXT_OF_KIN_RELATIONSHIPS",
            "TITLES");
  }

  @Test
  void applicantLookupsPageActiveOptionsByStableCodeWithoutExposingPrivateSets() throws Exception {
    var mvc = MockMvcBuilders.standaloneSetup(new CoreAccessRegisterController(access)).build();
    var titles =
        entityManager
            .createQuery("from LookupSet where code = 'TITLES'", LookupSet.class)
            .getSingleResult();
    entityManager.persist(new LookupValue(titles, "CUSTOM", "Configured title", 1, true));
    entityManager.persist(new LookupValue(titles, "HIDDEN", "Hidden title", 0, false));
    entityManager.flush();
    usageDatabase
        .sql("update lookup_values set deleted_at = now() where lookup_set_id = ? and code = 'MR'")
        .param(titles.getId())
        .update();
    String path = "/api/core/lookups/applicantProfile/{dataset}";
    mvc.perform(get(path, "TITLES").param("size", "1").param("deleted", "true"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.totalElements").value(4))
        .andExpect(jsonPath("$.items[0].id").value("CUSTOM"))
        .andExpect(jsonPath("$.items[0].name").value("Configured title"))
        .andExpect(jsonPath("$.items[0].lookupSetId").doesNotExist());
    mvc.perform(get(path, "TITLES").param("page", "1").param("size", "1"))
        .andExpect(jsonPath("$.items[0].id").value("MRS"));
    mvc.perform(
            get(path, "TITLES").param("ids", "HIDDEN,MR,CUSTOM,MS").param("search", "Configured"))
        .andExpect(jsonPath("$.totalElements").value(1))
        .andExpect(jsonPath("$.items[0].id").value("CUSTOM"));
    mvc.perform(get(path, "GENDERS").param("id", "FEMALE"))
        .andExpect(jsonPath("$.items[0].name").value("Female"));
    mvc.perform(get(path, "DISABILITY_STATUSES"))
        .andExpect(jsonPath("$.totalElements").value(3))
        .andExpect(jsonPath("$.items[2].id").value("OTHER"))
        .andExpect(jsonPath("$.items[2].name").value("Other"));
    mvc.perform(get(path, "NEXT_OF_KIN_RELATIONSHIPS"))
        .andExpect(jsonPath("$.totalElements").value(6));
    mvc.perform(get(path, "APPLICANT_CATEGORIES").param("ids", "CLE,SADC"))
        .andExpect(jsonPath("$.totalElements").value(2));
    mvc.perform(get(path, "DOCUMENT_TYPES")).andExpect(status().isBadRequest());
    usageDatabase
        .sql("update lookup_sets set deleted_at = now() where code = 'MARITAL_STATUSES'")
        .update();
    mvc.perform(get(path, "MARITAL_STATUSES")).andExpect(jsonPath("$.totalElements").value(0));
  }

  @Test
  void checksAcademicUnitReferencesAgainstTheMigratedSchema() {
    var usage =
        new zw.ac.uz.emhare.coreidentity.api.controller.AcademicUnitUsageController(usageDatabase);
    org.assertj.core.api.Assertions.assertThat(usage.referenced(java.util.UUID.randomUUID()))
        .isFalse();
  }

  @Test
  void emptyAssignedQueueExecutesOnPostgresql() {
    assertThat(tasks.findAccessibleQueue(UUID.randomUUID(), List.of(WorkflowTaskStatus.OPEN), NOW))
        .isEmpty();
  }

  @Test
  void scopedQueueExcludesOtherUnitsAndSortsUndatedTasksLastWithoutDuplicates() {
    String reference = UUID.randomUUID().toString();
    PlatformUser user =
        new PlatformUser(UUID.randomUUID(), reference, reference + "@example.test", "Task Staff");
    user.activate();
    entityManager.persist(user);
    Role role =
        entityManager
            .createQuery(
                "select role from Role role where role.code = 'ACADEMIC_UNIT_STAFF'", Role.class)
            .getSingleResult();
    UUID unit = UUID.randomUUID();
    entityManager.persist(new UserRoleAssignment(user, role, unit, NOW.minusSeconds(60)));
    WorkflowInstance workflow =
        new WorkflowInstance(
            "TASK_TEST",
            "APPLICATION",
            UUID.randomUUID(),
            reference,
            "Isolated task test",
            user.getId(),
            NOW);
    entityManager.persist(workflow);
    var undated = task(workflow, role, unit, null);
    var later = task(workflow, role, unit, NOW.plusSeconds(60));
    var earlier = task(workflow, role, unit, NOW);
    task(workflow, role, UUID.randomUUID(), NOW.minusSeconds(60));
    entityManager.flush();
    assertThat(
            new zw.ac.uz.emhare.coreidentity.api.controller.AcademicUnitUsageController(
                    usageDatabase)
                .referenced(unit))
        .isTrue();
    var register =
        new WorkflowTaskRegister(
            reader, tasks, workflowService, java.time.Clock.fixed(NOW, java.time.ZoneOffset.UTC));
    var mine =
        register.read(
            Map.of("search", "Review", "sort", "assignedTo", "size", "1", "page", "1"),
            user.getId());
    assertThat(mine.items()).hasSize(1);
    assertThat(mine.totalElements()).isEqualTo(3);
    assertThat(mine.counts().get(WorkflowTaskStatus.OPEN)).isEqualTo(3);
    assertThat(register.read(Map.of("id", earlier.getId().toString()), null).items()).hasSize(1);
    assertThat(
            register
                .read(Map.of("filter.title", "Review", "sort", "scopeLabel"), null)
                .totalElements())
        .isEqualTo(4);
    assertThat(access.roles(Map.of("search", "ACADEMIC_UNIT_STAFF", "size", "1")).items())
        .hasSize(1);
    assertThat(access.permissions(Map.of("search", "core", "size", "1")).items()).hasSize(1);
    assertThat(
            access
                .grants(Map.of("roleId", role.getId().toString(), "search", "read"))
                .totalElements())
        .isNotNegative();
    assertThat(access.accessAreas(role.getId())).isNotNull();
    assertThat(
            access
                .assignments(
                    Map.of("userId", user.getId().toString(), "current", "true", "search", "staff"))
                .items())
        .hasSize(1);
    assertThat(access.countries(Map.of("search", "ZW", "deleted", "true")).items()).isEmpty();
    assertThat(access.lookupSets(Map.of("search", "test", "deleted", "true")).items()).isEmpty();
    assertThat(
            access
                .lookupValues(
                    Map.of("lookupSetId", UUID.randomUUID().toString(), "deleted", "true"))
                .items())
        .isEmpty();
    assertThat(tasks.countByTaskStatus())
        .singleElement()
        .satisfies(
            group -> {
              assertThat(group.getStatus()).isEqualTo(WorkflowTaskStatus.OPEN);
              assertThat(group.getTaskCount()).isEqualTo(4L);
            });
    assertThat(tasks.findAccessibleQueue(user.getId(), List.of(WorkflowTaskStatus.OPEN), NOW))
        .containsExactly(earlier, later, undated);
  }

  private WorkflowTask task(WorkflowInstance workflow, Role role, UUID unit, Instant dueAt) {
    WorkflowTask task =
        new WorkflowTask(
            workflow,
            UUID.randomUUID().toString(),
            "Review",
            "Review test evidence",
            null,
            role,
            WorkflowScopeType.ACADEMIC_UNIT,
            unit,
            dueAt);
    entityManager.persist(task);
    return task;
  }

  @Autowired zw.ac.uz.emhare.coreidentity.audit.LoginFailureStore failures;

  @Test
  void importedFailuresAreIdempotentAndOnlyVerifiedSubjectsAppearOnProfiles() {
    var user = new PlatformUser(UUID.randomUUID(), "linked", "linked@example.test", "Linked");
    entityManager.persist(user);
    entityManager.flush();
    var attempt =
        new zw.ac.uz.emhare.coreidentity.audit.KeycloakLoginError(
            "known",
            NOW.toEpochMilli(),
            "LOGIN_ERROR",
            "emhare-web",
            user.getKeycloakUserId().toString(),
            "192.0.2.11",
            "invalid_user_credentials");
    var unknown =
        new zw.ac.uz.emhare.coreidentity.audit.KeycloakLoginError(
            "anonymous",
            NOW.toEpochMilli(),
            "LOGIN_ERROR",
            "emhare-web",
            null,
            "192.0.2.12",
            "user_not_found");
    var missing =
        new zw.ac.uz.emhare.coreidentity.audit.KeycloakLoginError(
            "missing",
            NOW.toEpochMilli(),
            "LOGIN_ERROR",
            "emhare-web",
            UUID.randomUUID().toString(),
            null,
            "user_disabled");
    var batch = List.of(attempt, unknown, missing);
    failures.save(batch);
    failures.save(batch);
    entityManager.flush();
    entityManager.clear();
    assertThat(failures.latest()).contains(NOW);
    var register = new CoreEventRegister(reader);
    var onlyFailures = Map.of("filter.outcome", "FAILURE");
    var global = register.loginEvents(onlyFailures).items();
    assertThat(global).hasSize(3);
    assertThat(global)
        .extracting(CoreEventRegister.LoginRow::username)
        .containsExactlyInAnyOrder("linked", "Unrecognised account", "Unrecognised account");
    assertThat(register.userLoginEvents(user.getId(), onlyFailures).items())
        .singleElement()
        .satisfies(
            row -> {
              assertThat(row.outcome()).isEqualTo(LoginOutcome.FAILURE);
              assertThat(row.ipAddress()).isEqualTo("192.0.2.11");
              assertThat(row.occurredAt()).isEqualTo(NOW);
            });
  }
}
