package zw.ac.uz.emhare.coreidentity.workflow;

import static org.assertj.core.api.Assertions.assertThat;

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
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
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
}
