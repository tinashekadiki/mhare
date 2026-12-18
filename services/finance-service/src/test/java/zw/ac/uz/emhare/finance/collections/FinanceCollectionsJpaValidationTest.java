package zw.ac.uz.emhare.finance.collections;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static zw.ac.uz.emhare.testsupport.security.WorkflowTestAuthentication.asRealmUser;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import zw.ac.uz.emhare.finance.payment.domain.model.ExchangeRate;
import zw.ac.uz.emhare.finance.payment.infrastructure.persistence.ExchangeRateRepository;

/**
 * Proves Flyway V10 and every Finance JPA/Envers mapping agree on PostgreSQL 18. @author Tinashe K
 */
@Testcontainers
@SpringBootTest(
    properties = {
      "spring.task.scheduling.enabled=false",
      "spring.rabbitmq.listener.simple.auto-startup=false",
      "management.health.rabbit.enabled=false"
    })
class FinanceCollectionsJpaValidationTest {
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

  @Autowired ApplicationContext applicationContext;

  @Autowired org.springframework.jdbc.core.simple.JdbcClient usageDatabase;

  @Test
  void checksAcademicUnitReferencesAgainstTheMigratedSchema() {
    var usage = new zw.ac.uz.emhare.finance.api.controller.AcademicUnitUsageController(usageDatabase);
    org.assertj.core.api.Assertions.assertThat(usage.referenced(java.util.UUID.randomUUID())).isFalse();
  }

  @Test
  void startsWithValidatedCollectionsMappings() {
    assertNotNull(applicationContext.getBean(GovernedFinanceCollectionsService.class));
  }

  @Autowired ExchangeRateRepository rates;

  @Autowired JdbcTemplate database;

  @Test
  void storesSelfApprovalAndEnversEvidenceAndRejectsAnUnattributedSelfDecision() {
    var maker = UUID.randomUUID();
    var now = Instant.now();
    var rate =
        rates.saveAndFlush(
            new ExchangeRate(
                "ZWG", new BigDecimal("0.0375"), now, null, "Treasury test", null, maker));
    assertThatThrownBy(
            () ->
                database.update(
                    "UPDATE exchange_rates SET approved_by_user_id = prepared_by_user_id WHERE id = ?",
                    rate.getId()))
        .isInstanceOf(DataIntegrityViolationException.class);
    asRealmUser(
        maker,
        "finance-officer",
        () ->
            assertThatThrownBy(() -> rate.approve(maker, now, "Reviewed rate evidence"))
                .isInstanceOf(IllegalStateException.class));
    asRealmUser(
        maker,
        "system-admin",
        () -> {
          rate.approve(maker, now, "Reviewed rate evidence");
          rates.saveAndFlush(rate);
        });
    assertThat(rates.findById(rate.getId()).orElseThrow().getSysadminDecisions())
        .containsEntry("approval", maker);
    assertThat(
            database.queryForObject(
                "SELECT sysadmin_decisions ->> 'approval' FROM exchange_rates_aud WHERE id = ? ORDER BY rev DESC LIMIT 1",
                String.class,
                rate.getId()))
        .isEqualTo(maker.toString());
  }
}
