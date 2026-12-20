package zw.ac.uz.emhare.examstimetabling;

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

/** Validates the scoped exam registers against PostgreSQL. @author Tinashe K */
@Testcontainers
@SpringBootTest(
    properties = {
      "spring.rabbitmq.listener.simple.auto-startup=false",
      "management.health.rabbit.enabled=false",
      "emhare.messaging.integration-enabled=false",
      "eureka.client.enabled=false"
    })
class ExamRegisterPostgresqlTest {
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

  @Autowired zw.ac.uz.emhare.examstimetabling.setup.ExamSetupRegister setup;

  @Test
  void setupReadsAreScopedAndBounded() {
    var api =
        new zw.ac.uz.emhare.examstimetabling.setup.api.controller.ExamSetupRegisterController(
            setup);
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
        List.of("venueTypes", "venues", "sessions", "requirements", "slots", "availability")) {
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
    for (String dataset : List.of("venueTypes")) {
      assertThat(api.lookup(dataset, scope).items()).isEmpty();
      assertThat(api.lookup(dataset, Map.of("ids", UUID.randomUUID().toString())).items())
          .isEmpty();
    }
    assertThatIllegalArgumentException().isThrownBy(() -> api.page("invalid", Map.of()));
    assertThatIllegalArgumentException()
        .isThrownBy(() -> api.page("venueTypes", Map.of("size", "101")));
    assertThatIllegalArgumentException()
        .isThrownBy(() -> api.page("venueTypes", Map.of("sort", "invalid")));
  }

  @Autowired zw.ac.uz.emhare.examstimetabling.invigilation.InvigilationRegister invigilation;

  @Test
  void paginatesPublishedInvigilationEvidence() {
    var api =
        new zw.ac.uz.emhare.examstimetabling.invigilation.api.controller
            .InvigilationRegisterController(invigilation);
    var query =
        Map.of(
            "size",
            "2",
            "search",
            "test",
            "filter.status",
            "OPEN",
            "parentId",
            UUID.randomUUID().toString());
    assertThat(api.rooms(query).items()).isEmpty();
    var controls = Map.of("size", "2", "search", "test", "parentId", UUID.randomUUID().toString());
    assertThat(api.attendance(controls).items()).isEmpty();
    assertThat(api.candidates(controls).items()).isEmpty();
    assertThat(api.incidents(controls).items()).isEmpty();
  }
}
