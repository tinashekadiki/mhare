package zw.ac.uz.emhare.assessmentresults.result;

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
import zw.ac.uz.emhare.assessmentresults.result.api.controller.ResultPublicationController;

/** Validates the scoped result registers against PostgreSQL. @author Tinashe K */
@Testcontainers
@SpringBootTest(
    properties = {
      "spring.rabbitmq.listener.simple.auto-startup=false",
      "management.health.rabbit.enabled=false",
      "emhare.messaging.integration-enabled=false",
      "eureka.client.enabled=false"
    })
class PublishedResultRegisterPostgresqlTest {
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

  @Autowired ResultPublicationService service;

  @Test
  void appliesCurrentVersionPeriodAndColumnCriteriaInPostgresql() {
    UUID periodId = UUID.randomUUID();
    var query =
        Map.of(
            "sort",
            "moduleCode",
            "direction",
            "desc",
            "search",
            "CSC",
            "filter.studentNumber",
            "R1");
    var controller = new ResultPublicationController(service, null);
    assertThat(controller.publishedResults("R", 1, 25, periodId, query).content()).isEmpty();
    assertThat(controller.publishedResults("", 0, 25, null, Map.of()).totalElements()).isZero();
    var queue = controller.amendments(periodId, 0, 25, query);
    assertThat(queue.content()).isEmpty();
    assertThat(queue.counts()).isEmpty();
    assertThat(service.amendments(null, 0, 25, Map.of()).totalElements()).isZero();
  }

  @Autowired zw.ac.uz.emhare.assessmentresults.assessment.AssessmentRegister assessmentRegister;

  @Test
  void assessmentQueuesSupportScopeAndSearch() {
    var assessment =
        new zw.ac.uz.emhare.assessmentresults.assessment.api.controller
            .AssessmentRegisterController(assessmentRegister);
    var id = UUID.randomUUID().toString();
    var params =
        Map.of(
            "academicPeriodId",
            id,
            "parentId",
            id,
            "rosterId",
            id,
            "search",
            "U",
            "size",
            "10",
            "page",
            "1");
    assessment.offerings(params);
    assessment.approvedOfferings(params);
    assessment.components(params);
    assessment.sources(params);
    assessment.roster(params);
    assessment.amendments(params);
    assessment.calculations(params);
  }

  @Autowired zw.ac.uz.emhare.assessmentresults.result.PublicationRegister resultRegister;

  @Test
  void resultQueuesSupportScopeAndSearch() {
    var result =
        new zw.ac.uz.emhare.assessmentresults.result.api.controller.PublicationRegisterController(
            resultRegister);
    var id = UUID.randomUUID().toString();
    var params =
        Map.of(
            "academicPeriodId",
            id,
            "parentId",
            id,
            "rosterId",
            id,
            "search",
            "U",
            "size",
            "10",
            "page",
            "1");
    assertThat(result.correctionSources(UUID.randomUUID(), params).items()).isEmpty();
    assertThatIllegalArgumentException()
        .isThrownBy(() -> result.correctionSources(UUID.randomUUID(), Map.of("sort", "bogus")));
    result.grading(params);
    result.approvedGrading(params);
    result.batches(params);
    result.batchResults(params);
  }

  @Autowired zw.ac.uz.emhare.assessmentresults.progression.ProgressionRegister progressionRegister;

  @Test
  void progressionQueuesSupportScopeAndSearch() {
    var progression =
        new zw.ac.uz.emhare.assessmentresults.progression.api.controller
            .ProgressionRegisterController(progressionRegister);
    var id = UUID.randomUUID().toString();
    var params =
        Map.of(
            "academicPeriodId",
            id,
            "parentId",
            id,
            "rosterId",
            id,
            "search",
            "U",
            "size",
            "10",
            "page",
            "1");
    progression.rules(params);
    progression.approvedRules(params);
    progression.scopes(params);
    progression.rosters(params);
    progression.decisions(params);
    progression.decisionResults(params);
  }
}
