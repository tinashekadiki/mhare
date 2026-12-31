package zw.ac.uz.emhare.finance.collections;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static zw.ac.uz.emhare.testsupport.security.WorkflowTestAuthentication.asRealmUser;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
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
import zw.ac.uz.emhare.finance.collections.api.controller.FinanceCollectionsController;
import zw.ac.uz.emhare.finance.collections.api.model.FinanceCollectionsApiModels.*;
import zw.ac.uz.emhare.finance.collections.domain.model.StudentAccountPayment.PaymentChannel;
import zw.ac.uz.emhare.finance.collections.infrastructure.persistence.StudentAccountRegister;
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
    var usage =
        new zw.ac.uz.emhare.finance.api.controller.AcademicUnitUsageController(usageDatabase);
    org.assertj.core.api.Assertions.assertThat(usage.referenced(java.util.UUID.randomUUID()))
        .isFalse();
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
                    "UPDATE exchange_rates SET approved_by_user_id = prepared_by_user_id WHERE id ="
                        + " ?",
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
                "SELECT sysadmin_decisions ->> 'approval' FROM exchange_rates_aud WHERE id = ?"
                    + " ORDER BY rev DESC LIMIT 1",
                String.class,
                rate.getId()))
        .isEqualTo(maker.toString());
  }

  @Autowired StudentAccountRegister accountRegister;

  @Test
  @org.springframework.transaction.annotation.Transactional
  void pagesAccountBalancesAndOnlyOffersMatchingActiveAccounts() {
    database.update(
        """
insert into student_finance_accounts
  (id, account_number, student_id, student_number, user_id, source_offer_id, primary_email,
   base_currency_code,status,opened_at,created_at,updated_at,version)
select gen_random_uuid(), 'TEST'||n, gen_random_uuid(), 'TEST'||n, gen_random_uuid(), gen_random_uuid(),
   'test'||n||'@example.org','USD',case when n=3 then 'ON_HOLD' else 'ACTIVE' end,now(),now(),now(),0
from generate_series(1,3) as n
""");
    var controller = new FinanceCollectionsController(null, null, accountRegister);
    var query =
        Map.of(
            "search",
            "test",
            "filter.primaryEmail",
            "example.org",
            "sort",
            "studentNumber",
            "direction",
            "desc");
    var accounts = controller.accounts(1, 1, query);
    assertThat(accounts.totalElements()).isEqualTo(3);
    var account = accounts.items().getFirst();
    assertThat(account.studentNumber()).isEqualTo("TEST2");
    assertThat(account.baseBalance()).isZero();
    assertThat(controller.accountTotals().active()).isEqualTo(2);
    assertThat(controller.accountCount()).isEqualTo(3);
    assertThat(controller.accountLookup(0, 25, null, Map.of("search", "TEST")).totalElements())
        .isEqualTo(2);
    assertThat(
            controller
                .accountLookup(0, 25, List.of(account.id()), Map.of())
                .items()
                .getFirst()
                .name())
        .isEqualTo("test2@example.org");
    assertThat(controller.accounts(0, 25, Map.of("search", "%")).items()).isEmpty();

    var service = applicationContext.getBean(GovernedFinanceCollectionsService.class);
    var dashboard =
        new zw.ac.uz.emhare.finance.api.controller.FinanceDashboardController(usageDatabase);
    assertThat(dashboard.feeCounts().activeDefinitions()).isZero();
    assertThat(dashboard.feeCounts().pricingAttention()).isZero();
    assertThat(dashboard.billingCounts().pendingApproval()).isZero();
    assertThat(dashboard.billingCounts().postedInvoices()).isZero();
    assertThat(dashboard.collectionCounts().draftCreditNotes()).isZero();
    assertThat(dashboard.collectionCounts().unratedPayments()).isZero();
    var capture =
        service.capture(
            new CapturePayment(
                null,
                "Payer",
                "Bank",
                "test-1",
                PaymentChannel.BANK_TRANSFER,
                "USD",
                new BigDecimal("12.75"),
                Instant.now().minusSeconds(5),
                "test-payment-fingerprint"),
            UUID.randomUUID());
    assertThat(dashboard.collectionCounts().pending()).isEqualTo(1);
    var payment =
        service.decidePayment(
            capture.id(),
            "reconcile",
            new ControlledDecision("Reconciled", capture.version()),
            UUID.randomUUID());
    assertThat(controller.accountTotals().credit()).isZero();
    assertThat(dashboard.collectionCounts().reconciled()).isEqualTo(1);
    service.resolveSuspense(
        payment.id(),
        new ResolveSuspense(account.id(), "Verified", payment.version()),
        UUID.randomUUID());
    assertThat(controller.accountTotals().credit()).isEqualByComparingTo("12.75");
    assertThat(service.baseBalance(account.id())).isEqualByComparingTo("-12.75");
    assertThat(
            controller
                .accounts(0, 1, Map.of("sort", "baseBalance"))
                .items()
                .getFirst()
                .baseBalance())
        .isEqualByComparingTo("-12.75");
    service.reversePayment(
        payment.id(), new ControlledDecision("Reversed", payment.version()), UUID.randomUUID());
    assertThat(service.baseBalance(account.id())).isZero();
    assertThat(accountRegister.baseBalance(account.id())).isZero();
    var statement = controller.statement(account.id(), 1, 1, Map.of());
    assertThat(statement.totalElements()).isEqualTo(2);
    assertThat(statement.lines().getFirst().runningBaseBalance()).isZero();
    var filtered =
        controller.statement(
            account.id(),
            0,
            25,
            Map.of("search", "reversal", "sort", "reference", "direction", "desc"));
    assertThat(filtered.totalElements()).isEqualTo(1);
    assertThat(filtered.lines().getFirst().runningBaseBalance()).isZero();
    assertThatThrownBy(() -> controller.statement(UUID.randomUUID(), 0, 1, Map.of()))
        .isInstanceOf(IllegalArgumentException.class);
    assertThat(dashboard.collectionCounts().reconciled()).isZero();
    assertThat(controller.accountTotals().credit()).isZero();
    assertThatThrownBy(() -> controller.accounts(0, 101, Map.of()))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> controller.accountLookup(0, 25, List.of(), Map.of()))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Autowired zw.ac.uz.emhare.finance.FinanceRegisters registers;

  @Test
  void boundsAndSearchesEveryFinanceRegisterInPostgres() {
    for (String name :
        List.of(
            "structureLines",
            "applicationOptions",
            "billingEvents",
            "billingPolicies",
            "invoices",
            "invoiceLines",
            "applicationPayments",
            "payments",
            "allocations",
            "creditNotes",
            "exchangeRates",
            "catalogues",
            "structures",
            "feeLines",
            "discounts",
            "clearancePolicies")) {
      var result =
          registers.page(
              name,
              0,
              1,
              Map.of(
                  "search",
                  "100%_",
                  "invoiceId",
                  UUID.randomUUID().toString(),
                  "structureId",
                  UUID.randomUUID().toString(),
                  "application",
                  "false"));
      assertThat(result.items()).isEmpty();
      var scoped =
          registers.page(
              name,
              1,
              10,
              Map.of(
                  "lookup",
                  "true",
                  "id",
                  UUID.randomUUID().toString(),
                  "invoiceId",
                  UUID.randomUUID().toString(),
                  "structureId",
                  UUID.randomUUID().toString(),
                  "application",
                  "true",
                  "status",
                  "ACTIVE",
                  "chargeType",
                  "DINING",
                  "excludeStatus",
                  "RETIRED",
                  "currency",
                  "USD",
                  "accountId",
                  UUID.randomUUID().toString()));
      assertThat(scoped.items()).isEmpty();
      assertThat(result.totalElements()).isZero();
      assertThatThrownBy(() -> registers.page(name, 0, 101, Map.of()))
          .isInstanceOf(IllegalArgumentException.class);
    }
    for (String queue : List.of("UNRATED", "PENDING", "SUSPENSE", "RECONCILED", "REVERSED")) {
      assertThat(registers.page("payments", 0, 1, Map.of("queue", queue)).items().size())
          .isLessThanOrEqualTo(1);
    }
    assertThat(registers.page("allocations", 0, 1, Map.of("reversed", "true")).items().size())
        .isLessThanOrEqualTo(1);
    assertThat(registers.page("structures", 1, 1, Map.of("status", "ALL")).counts()).isEmpty();
    assertThatThrownBy(() -> registers.page("invalid", 0, 1, Map.of()))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> registers.page("payments", 0, 1, Map.of("queue", "invalid")))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> registers.page("payments", 0, 1, Map.of("ids", "x,".repeat(102))))
        .isInstanceOf(IllegalArgumentException.class);
    var maker = UUID.randomUUID();
    var selected =
        rates.saveAndFlush(
            new ExchangeRate(
                "ZWG",
                new BigDecimal("0.0398"),
                Instant.now(),
                null,
                "REGISTER_TEST",
                null,
                maker));
    var result =
        registers.page(
            "exchangeRates",
            0,
            1,
            Map.of(
                "sourceCurrencyCode",
                "ZWG",
                "ids",
                selected.getId().toString(),
                "filter.sourceName",
                "REGISTER_TEST",
                "sort",
                "rateToBase",
                "direction",
                "desc"));
    assertThat(result.items()).hasSize(1);
    assertThat(result.totalElements()).isEqualTo(1);
    assertThat(result.items().getFirst())
        .containsEntry("sourceCurrencyCode", "ZWG")
        .containsEntry("id", selected.getId());
    assertThat(
            registers
                .page(
                    "exchangeRates",
                    0,
                    1,
                    Map.of("id", selected.getId().toString(), "lookup", "true"))
                .items()
                .getFirst())
        .doesNotContainKey("version");
    assertThatThrownBy(() -> registers.page("payments", 0, 1, Map.of("sort", "bad")))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> registers.page("invoiceLines", 0, 1, Map.of()))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  @org.springframework.transaction.annotation.Transactional
  void filtersPricesBeforePaginationAndReturnsRealApprovalEvidence() {
    var catalogue = UUID.randomUUID();
    database.update(
        """
        insert into finance_fee_catalogues(id,code,name,charge_type,receivable_account_code,revenue_account_code,status,
        prepared_by_user_id,activated_by_user_id,activated_at,activation_reason,created_at,updated_at,version)
        values (?,'FEETEST','Fee test','PROGRAMME','AR','REV','ACTIVE',gen_random_uuid(),gen_random_uuid(),now(),'Minute 1',now(),now(),0)
        """,
        catalogue);
    database.update(
        """
        insert into finance_fee_rules(id,fee_catalogue_id,rule_version,transaction_currency_code,transaction_amount,
        base_amount,rating_status,effective_from,status,prepared_by_user_id,created_at,updated_at,version)
        values (gen_random_uuid(),?,1,'USD',15,15,'RATED',now(),'DRAFT',gen_random_uuid(),now(),now(),0),
               (gen_random_uuid(),?,2,'ZWG',90,null,'UNRATED',now(),'PENDING_RATE',gen_random_uuid(),now(),now(),0)
        """,
        catalogue,
        catalogue);
    for (String rating : List.of("UNRATED", "RATED")) {
      var page = registers.page("feeLines", 0, 1, Map.of("search", "FEETEST", "rating", rating));
      assertThat(page.totalElements()).isEqualTo(1);
      assertThat(page.items().getFirst())
          .containsEntry("ratingStatus", rating)
          .containsEntry("activationReason", "Minute 1");
      assertThat(registers.page("structures", 0, 1, Map.of("rating", rating)).totalElements())
          .isZero();
    }
    assertThat(
            registers
                .page("feeLines", 0, 1, Map.of("priceStatus", "DRAFT", "search", "FEETEST"))
                .totalElements())
        .isEqualTo(1);
    assertThat(
            registers
                .page("feeLines", 0, 1, Map.of("priceStatus", "APPROVED", "search", "FEETEST"))
                .totalElements())
        .isZero();
  }
}
