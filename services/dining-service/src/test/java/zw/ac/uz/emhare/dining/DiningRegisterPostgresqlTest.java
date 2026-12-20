package zw.ac.uz.emhare.dining;

import static org.assertj.core.api.Assertions.*;

import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.*;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/** Validates the scoped dining registers against PostgreSQL. @author Tinashe K */
@Testcontainers
@SpringBootTest(
    properties = {
      "spring.rabbitmq.listener.simple.auto-startup=false",
      "management.health.rabbit.enabled=false",
      "emhare.messaging.integration-enabled=false",
      "eureka.client.enabled=false"
    })
class DiningRegisterPostgresqlTest {
  @Container
  static final PostgreSQLContainer postgres =
      new PostgreSQLContainer(DockerImageName.parse("postgres:18-alpine"));

  @DynamicPropertySource
  static void database(DynamicPropertyRegistry p) {
    org.flywaydb.core.Flyway.configure()
        .dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
        .load()
        .migrate();
    p.add("spring.datasource.url", postgres::getJdbcUrl);
    p.add("spring.datasource.username", postgres::getUsername);
    p.add("spring.datasource.password", postgres::getPassword);
  }

  @Autowired zw.ac.uz.emhare.dining.setup.DiningSetupRegister setup;

  @Test
  void setupReadsAreScopedAndBounded() {
    var api = new zw.ac.uz.emhare.dining.setup.api.controller.DiningSetupRegisterController(setup);
    var scope =
        Map.of(
            "academicPeriodId",
            UUID.randomUUID().toString(),
            "studentId",
            UUID.randomUUID().toString(),
            "startDate",
            "2026-01-01",
            "endDate",
            "2026-12-31",
            "search",
            "A",
            "parentId",
            UUID.randomUUID().toString());
    assertThat(api.summary(scope)).isNotEmpty();
    for (String dataset :
        List.of(
            "diningHalls",
            "mealOptions",
            "serviceTimes",
            "diningPlans",
            "planMeals",
            "hallAssignmentRules",
            "attendantAssignments")) {
      assertThat(api.page(dataset, scope).items()).isEmpty();
      assertThat(
              api.page(
                      dataset,
                      Map.of(
                          "id",
                          UUID.randomUUID().toString(),
                          "parentId",
                          UUID.randomUUID().toString()))
                  .totalElements())
          .isZero();
    }
    for (String dataset : List.of("diningHalls", "mealOptions", "diningPlans")) {
      assertThat(api.lookup(dataset, scope).items()).isEmpty();
      assertThat(api.lookup(dataset, Map.of("ids", UUID.randomUUID().toString())).items())
          .isEmpty();
    }
    assertThatIllegalArgumentException().isThrownBy(() -> api.page("invalid", Map.of()));
    assertThatIllegalArgumentException()
        .isThrownBy(() -> api.page("diningHalls", Map.of("size", "101")));
    assertThatIllegalArgumentException()
        .isThrownBy(() -> api.page("diningHalls", Map.of("sort", "invalid")));
  }

  @Autowired zw.ac.uz.emhare.dining.operations.DiningOperationsRegister operations;

  @Test
  void operationsReadsAreScopedAndBounded() {
    var api =
        new zw.ac.uz.emhare.dining.operations.api.controller.DiningOperationsRegisterController(
            operations);
    var scope =
        Map.of(
            "academicPeriodId",
            UUID.randomUUID().toString(),
            "studentId",
            UUID.randomUUID().toString(),
            "startDate",
            "2026-01-01",
            "endDate",
            "2026-12-31",
            "search",
            "A",
            "parentId",
            UUID.randomUUID().toString());
    assertThat(api.summary(scope)).isNotEmpty();
    for (String dataset :
        List.of(
            "assignments",
            "sessions",
            "dietaryRequirements",
            "attendanceEvents",
            "workflowEvents")) {
      assertThat(api.page(dataset, scope).items()).isEmpty();
      assertThat(
              api.page(
                      dataset,
                      Map.of(
                          "id",
                          UUID.randomUUID().toString(),
                          "parentId",
                          UUID.randomUUID().toString()))
                  .totalElements())
          .isZero();
    }
    for (String dataset : List.of("sessions")) {
      assertThat(api.lookup(dataset, scope).items()).isEmpty();
      assertThat(api.lookup(dataset, Map.of("ids", UUID.randomUUID().toString())).items())
          .isEmpty();
    }
    assertThatIllegalArgumentException().isThrownBy(() -> api.page("invalid", Map.of()));
    assertThatIllegalArgumentException()
        .isThrownBy(() -> api.page("assignments", Map.of("size", "101")));
    assertThatIllegalArgumentException()
        .isThrownBy(() -> api.page("assignments", Map.of("sort", "invalid")));
  }

  @Test
  void pagesAcademicPeriodAttendanceStatistics() {
    var api =
        new zw.ac.uz.emhare.dining.operations.api.controller.DiningOperationsRegisterController(
            operations);
    assertThat(
            api.page(
                    "attendanceStatistics",
                    Map.of(
                        "academicPeriodCode", "CURRENT", "search", "CURRENT", "sort", "admitted"))
                .totalElements())
        .isZero();
    assertThat(api.page("attendanceStatistics", Map.of()).items()).isEmpty();
  }

  @Autowired org.springframework.jdbc.core.JdbcTemplate jdbc;

  @org.springframework.transaction.annotation.Transactional
  @Test
  void retainsTotalAndStableOrderingOnLaterPages() {
    for (int index = 0; index < 31; index++) {
      jdbc.update(
          "insert into"
              + " dining_halls(id,code,name,location_description,service_capacity,active,created_at,updated_at,version)"
              + " values (?,?,?,'Campus',12,?,now(),now(),0)",
          UUID.randomUUID(),
          String.format("R%02d", index),
          "Dining hall",
          index < 30);
    }
    var api = new zw.ac.uz.emhare.dining.setup.api.controller.DiningSetupRegisterController(setup);
    assertThat(api.page("diningHalls", Map.of("size", "5")).items()).hasSize(5);
    assertThatIllegalArgumentException()
        .isThrownBy(
            () -> api.lookup("diningHalls", Map.of("ids", (UUID.randomUUID() + ",").repeat(101))));
    assertThatIllegalArgumentException().isThrownBy(() -> api.lookup("serviceTimes", Map.of()));
    var rows =
        api.lookup(
            "diningHalls",
            Map.of(
                "page",
                "1",
                "size",
                "25",
                "sort",
                "code",
                "direction",
                "desc",
                "search",
                "dining",
                "filter.code",
                "R"));
    assertThat(rows.totalElements()).isEqualTo(30L);
    assertThat(rows.items()).hasSize(5);
    assertThat(rows.items().getFirst().toString()).contains("R04");
    assertThat(
            api.page("diningHalls", Map.of("filter.name", "Dining", "page", "2")).totalElements())
        .isEqualTo(31L);
  }
}
