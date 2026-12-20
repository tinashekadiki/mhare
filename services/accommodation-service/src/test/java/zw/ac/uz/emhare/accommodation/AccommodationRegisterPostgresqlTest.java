package zw.ac.uz.emhare.accommodation;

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

/** Validates the scoped accommodation registers against PostgreSQL. @author Tinashe K */
@Testcontainers
@SpringBootTest(
    properties = {
      "spring.rabbitmq.listener.simple.auto-startup=false",
      "management.health.rabbit.enabled=false",
      "emhare.messaging.integration-enabled=false",
      "eureka.client.enabled=false"
    })
class AccommodationRegisterPostgresqlTest {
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

  @Autowired zw.ac.uz.emhare.accommodation.setup.AccommodationSetupRegister setup;

  @Test
  void setupReadsAreScopedAndBounded() {
    var api =
        new zw.ac.uz.emhare.accommodation.setup.api.controller.AccommodationSetupRegisterController(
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
        List.of("premises", "roomTypes", "residenceHalls", "rooms", "applicationPeriods")) {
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
    for (String dataset :
        List.of("premises", "roomTypes", "residenceHalls", "rooms", "applicationPeriods")) {
      assertThat(api.lookup(dataset, scope).items()).isEmpty();
      assertThat(api.lookup(dataset, Map.of("ids", UUID.randomUUID().toString())).items())
          .isEmpty();
    }
    assertThatIllegalArgumentException().isThrownBy(() -> api.page("invalid", Map.of()));
    assertThatIllegalArgumentException()
        .isThrownBy(() -> api.page("premises", Map.of("size", "101")));
    assertThatIllegalArgumentException()
        .isThrownBy(() -> api.page("premises", Map.of("sort", "invalid")));
  }

  @Autowired zw.ac.uz.emhare.accommodation.operations.AccommodationOperationsRegister operations;

  @Test
  void operationsReadsAreScopedAndBounded() {
    var api =
        new zw.ac.uz.emhare.accommodation.operations.api.controller
            .AccommodationOperationsRegisterController(operations);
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
        List.of("rates", "applications", "waitlistEntries", "allocations", "allocationEvents")) {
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
    for (String dataset : List.of("rates", "applications", "allocations")) {
      assertThat(api.lookup(dataset, scope).items()).isEmpty();
      assertThat(api.lookup(dataset, Map.of("ids", UUID.randomUUID().toString())).items())
          .isEmpty();
    }
    assertThatIllegalArgumentException().isThrownBy(() -> api.page("invalid", Map.of()));
    assertThatIllegalArgumentException().isThrownBy(() -> api.page("rates", Map.of("size", "101")));
    assertThatIllegalArgumentException()
        .isThrownBy(() -> api.page("rates", Map.of("sort", "invalid")));
  }
}
