package zw.ac.uz.emhare.finance.catalogue;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static zw.ac.uz.emhare.testsupport.security.WorkflowTestAuthentication.asRealmUser;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import zw.ac.uz.emhare.finance.catalogue.api.model.FinanceFeeStructureApiModels.CreateStructure;
import zw.ac.uz.emhare.finance.catalogue.api.model.FinanceFeeStructureApiModels.LineInput;
import zw.ac.uz.emhare.finance.catalogue.api.model.FinanceFeeStructureApiModels.ResolveStructure;
import zw.ac.uz.emhare.finance.catalogue.api.model.FinanceFeeStructureApiModels.StructureDecision;
import zw.ac.uz.emhare.finance.catalogue.domain.model.FinanceFeeCatalogue;
import zw.ac.uz.emhare.finance.catalogue.domain.model.FinanceFeeRule;
import zw.ac.uz.emhare.finance.catalogue.domain.model.FinanceFeeStructure;

/** Exercise independent Finance decisions across committed transactions. @author Tinashe K */
@Testcontainers
@SpringBootTest(
    properties = {
      "eureka.client.enabled=false",
      "spring.task.scheduling.enabled=false",
      "spring.rabbitmq.listener.simple.auto-startup=false",
      "management.health.rabbit.enabled=false"
    })
class FeeStructureApprovalPostgresqlTest {
  @Container
  static final PostgreSQLContainer POSTGRESQL =
      new PostgreSQLContainer(DockerImageName.parse("postgres:18-alpine"))
          .withDatabaseName("emhare_finance")
          .withUsername("emhare_service")
          .withPassword("emhare_test_password");

  @DynamicPropertySource
  static void database(DynamicPropertyRegistry registry) {
    Flyway.configure()
        .dataSource(POSTGRESQL.getJdbcUrl(), POSTGRESQL.getUsername(), POSTGRESQL.getPassword())
        .locations("classpath:db/migration")
        .load()
        .migrate();
    registry.add("spring.datasource.url", POSTGRESQL::getJdbcUrl);
    registry.add("spring.datasource.username", POSTGRESQL::getUsername);
    registry.add("spring.datasource.password", POSTGRESQL::getPassword);
  }

  @Autowired GovernedFinanceFeeStructureService structures;
  @Autowired JdbcTemplate database;

  @Test
  void independentApprovalEnablesPricingAndRetirementPreservesTheAuditTrail() {
    var maker = UUID.randomUUID();
    var checker = UUID.randomUUID();
    var level = UUID.randomUUID();
    var start = Instant.parse("2026-01-01T00:00:00Z");
    var context = FinanceFeeStructure.FeeContext.ACADEMIC;
    var lines =
        java.util.stream.Stream.of("TUITION", "LEVY")
            .map(
                code ->
                    new LineInput(
                        null,
                        "CHECK-" + code,
                        code,
                        null,
                        FinanceFeeCatalogue.ChargeType.PROGRAMME,
                        "AR-STUDENT",
                        "REV-" + code,
                        null,
                        new BigDecimal("20.00")))
            .toList();
    var draft =
        structures.create(
            new CreateStructure(
                "CHECK-FEES",
                "Schedule review",
                null,
                context,
                FinanceFeeStructure.ScopeType.INSTITUTION,
                null,
                null,
                null,
                level,
                "QA",
                "QA level",
                null,
                null,
                null,
                null,
                null,
                "USD",
                start,
                start.plusSeconds(60),
                lines,
                List.of()),
            maker);
    var request =
        new ResolveStructure(context, start, null, null, List.of(), level, "QA", null, null, null);
    var approval = new StructureDecision("Checked both charges", draft.version());
    asRealmUser(
        maker,
        "finance-officer",
        () ->
            assertThatThrownBy(() -> structures.move(draft.id(), "activate", approval, maker))
                .isInstanceOf(IllegalStateException.class));
    assertThatThrownBy(() -> structures.resolve(request))
        .hasMessageContaining("No active fee structure");
    asRealmUser(
        checker,
        "finance-manager",
        () -> structures.move(draft.id(), "activate", approval, checker));
    var active = structures.resolve(request);
    assertThat(active.id()).isEqualTo(draft.id());
    assertThat(active.preparedByUserId()).isEqualTo(maker);
    assertThat(active.activatedByUserId()).isEqualTo(checker);
    assertThat(active.lines())
        .hasSize(2)
        .allSatisfy(
            line -> {
              assertThat(line.status()).isEqualTo(FinanceFeeRule.Status.APPROVED);
              assertThat(line.baseAmount()).isEqualByComparingTo("20.00");
            });
    assertThatThrownBy(() -> structures.move(active.id(), "retire", approval, checker))
        .isInstanceOf(IllegalStateException.class);
    var retired =
        structures.move(
            active.id(),
            "retire",
            new StructureDecision("Schedule replaced", active.version()),
            checker);
    assertThat(retired.status()).isEqualTo(FinanceFeeStructure.Status.RETIRED);
    assertThatThrownBy(() -> structures.resolve(request))
        .hasMessageContaining("No active fee structure");
    assertThat(
            database.queryForList(
                "select status from finance_fee_structures_aud where id = ? order by rev",
                String.class,
                draft.id()))
        .containsExactly("DRAFT", "ACTIVE", "RETIRED");
  }
}
