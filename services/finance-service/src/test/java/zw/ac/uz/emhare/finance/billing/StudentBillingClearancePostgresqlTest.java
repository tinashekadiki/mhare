package zw.ac.uz.emhare.finance.billing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import zw.ac.uz.emhare.common.messaging.*;
import zw.ac.uz.emhare.finance.FinanceRegisters;
import zw.ac.uz.emhare.finance.billing.api.model.FinanceBillingApiModels.*;
import zw.ac.uz.emhare.finance.billing.domain.model.FinanceBillingPolicy;
import zw.ac.uz.emhare.finance.catalogue.GovernedFinanceFeeStructureService;
import zw.ac.uz.emhare.finance.catalogue.GovernedFinanceStudentDiscountService;
import zw.ac.uz.emhare.finance.catalogue.api.model.FinanceFeeStructureApiModels.CreateStructure;
import zw.ac.uz.emhare.finance.catalogue.api.model.FinanceFeeStructureApiModels.LineInput;
import zw.ac.uz.emhare.finance.catalogue.api.model.FinanceFeeStructureApiModels.StructureDecision;
import zw.ac.uz.emhare.finance.catalogue.api.model.FinanceStudentDiscountApiModels.*;
import zw.ac.uz.emhare.finance.catalogue.domain.model.FinanceFeeCatalogue;
import zw.ac.uz.emhare.finance.catalogue.domain.model.FinanceFeeStructure;
import zw.ac.uz.emhare.finance.catalogue.domain.model.FinanceStudentDiscountRule;
import zw.ac.uz.emhare.finance.clearance.StudentFinancialClearanceService;
import zw.ac.uz.emhare.finance.collections.GovernedFinanceCollectionsService;
import zw.ac.uz.emhare.finance.collections.api.model.FinanceCollectionsApiModels.*;
import zw.ac.uz.emhare.finance.collections.domain.model.StudentAccountPayment.PaymentChannel;
import zw.ac.uz.emhare.finance.collections.infrastructure.persistence.StudentAccountRegister;
import zw.ac.uz.emhare.finance.student.StudentFinanceAccountService;

/** Exercise independent Finance decisions across committed transactions. @author Tinashe K */
@Testcontainers
@SpringBootTest(
    properties = {
      "eureka.client.enabled=false",
      "spring.task.scheduling.enabled=false",
      "spring.rabbitmq.listener.simple.auto-startup=false",
      "management.health.rabbit.enabled=false"
    })
class StudentBillingClearancePostgresqlTest {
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
  @Autowired GovernedFinanceStudentDiscountService discounts;
  @Autowired GovernedFinanceBillingService billing;
  @Autowired StudentFinanceAccountService accounts;
  @Autowired GovernedFinanceCollectionsService collections;
  @Autowired StudentFinancialClearanceService clearance;
  @Autowired StudentAccountRegister ledger;
  @Autowired FinanceRegisters registers;
  private final UUID maker = UUID.randomUUID(),
      checker = UUID.randomUUID(),
      level = UUID.randomUUID(),
      student = UUID.randomUUID(),
      period = UUID.randomUUID(),
      session = UUID.randomUUID(),
      enrolment = UUID.randomUUID();
  private Instant effective;
  private String studentNumber;
  private String levelCode;

  private void approveRate(String value, Instant from, Instant to) {
    var rate =
        collections.createRate(
            new CreateExchangeRate("ZWG", new BigDecimal(value), from, to, "QA Treasury", null),
            maker);
    collections.moveRate(
        rate.id(), "approve", new ControlledDecision("Verified", rate.version()), checker);
  }

  private void approveTuition(String currency) {
    var line =
        new LineInput(
            null,
            "QA-TUITION-" + currency,
            "Tuition",
            null,
            FinanceFeeCatalogue.ChargeType.PROGRAMME,
            "AR",
            "REV",
            null,
            new BigDecimal("100.00"));
    var draft =
        structures.create(
            new CreateStructure(
                "QA-FEES-" + currency,
                "Tuition",
                null,
                FinanceFeeStructure.FeeContext.ACADEMIC,
                FinanceFeeStructure.ScopeType.INSTITUTION,
                null,
                null,
                null,
                level,
                levelCode,
                "Undergraduate",
                null,
                null,
                null,
                null,
                null,
                currency,
                effective,
                null,
                List.of(line),
                List.of()),
            maker);
    var structure =
        structures.move(
            draft.id(), "activate", new StructureDecision("Reviewed", draft.version()), checker);
    var fee = structure.lines().getFirst().feeCatalogueId();
    var concession =
        discounts.create(
            new CreateDiscount(
                "QA-DISCOUNT-" + currency,
                "Concession",
                null,
                null,
                null,
                0,
                null,
                null,
                null,
                level,
                levelCode,
                "Undergraduate",
                "1.1",
                FinanceStudentDiscountRule.TargetType.FEE_LINE,
                fee,
                new BigDecimal("10"),
                "QA-1",
                effective,
                null),
            maker);
    discounts.move(
        concession.id(),
        "activate",
        new DiscountDecision("Approved", concession.version()),
        checker);
    var policy =
        billing.createPolicy(
            new CreateBillingPolicy(
                "QA-BILL-" + currency,
                "Tuition",
                EmhareMessagingTopology.STUDENT_REGISTRATION_CONFIRMED_EVENT,
                fee,
                FinanceBillingPolicy.LineBasis.REGISTRATION,
                FinanceBillingPolicy.QuantityBasis.FIXED,
                BigDecimal.ONE,
                effective,
                effective.plusSeconds(3600)),
            maker);
    billing.movePolicy(
        policy.id(), "activate", new BillingDecision("Confirmed", policy.version()), checker);
  }

  private StudentFinancialClearanceRequestedEvent request() {
    return new StudentFinancialClearanceRequestedEvent(
        UUID.randomUUID(), 1, Instant.now(), session, student, studentNumber, enrolment, period);
  }

  @ParameterizedTest
  @CsvSource({"USD,UG,90.00,0.00", "ZWG,PG,4.50,0.30"})
  void discountedRegistrationIsBilledAllocatedAndClearedAtNetValue(
      String currency,
      String programmeLevel,
      BigDecimal baseDue,
      BigDecimal residualAfterReversal) {
    var otherDebits = ledger.totals().debit();
    studentNumber = "QA12345" + currency;
    levelCode = programmeLevel;
    effective =
        Instant.now()
            .minusSeconds(currency.equals("USD") ? 14400 : 7200)
            .truncatedTo(java.time.temporal.ChronoUnit.SECONDS);
    if (currency.equals("ZWG")) {
      var change = effective.plusSeconds(3600);
      approveRate("0.05", effective.minusSeconds(60), change);
      approveRate("0.04", change, null);
    }
    approveTuition(currency);
    var account =
        accounts.ensureAccount(
            new StudentFinanceAccountProvisioningRequestedEvent(
                UUID.randomUUID(),
                1,
                Instant.now(),
                UUID.randomUUID(),
                student,
                studentNumber,
                UUID.randomUUID(),
                UUID.randomUUID(),
                "qa@example.test"));
    var policy =
        clearance.create(
            new StudentFinancialClearanceService.CreatePolicy(
                "QA-CLEAR-" + currency, "Registration", period, BigDecimal.ZERO, effective, null),
            maker);
    clearance.activate(
        policy.id(), new StudentFinancialClearanceService.Decision("Approved"), checker);
    var today = LocalDate.now();
    var registration =
        new StudentRegistrationConfirmedEvent(
            UUID.randomUUID(),
            2,
            effective.plusSeconds(60),
            session,
            student,
            studentNumber,
            enrolment,
            UUID.randomUUID(),
            UUID.randomUUID(),
            UUID.randomUUID(),
            "SCI",
            "Science",
            level,
            levelCode,
            "Undergraduate",
            period,
            "SEM1",
            "Semester 1",
            today,
            today.plusMonths(4),
            1,
            List.of());
    var event = billing.importConfirmedRegistration(registration, maker).getFirst();
    var post = new PostInvoice(List.of(event.id()), today, today.plusDays(30), "Confirmed tuition");
    assertThatThrownBy(() -> billing.post(post, maker)).isInstanceOf(IllegalStateException.class);
    billing.decide(event.id(), true, new BillingDecision("Approved", event.version()), checker);
    var invoice = billing.post(post, maker);
    assertThat(invoice.netTransactionAmount()).isEqualByComparingTo("90");
    assertThat(invoice.lines()).hasSize(1);
    assertThatThrownBy(() -> billing.post(post, maker)).isInstanceOf(IllegalStateException.class);
    assertThat(ledger.baseBalance(account.getId())).isEqualByComparingTo(baseDue);
    assertThat(ledger.totals().debit()).isEqualByComparingTo(otherDebits.add(baseDue));
    assertThat(collections.baseBalance(account.getId())).isEqualByComparingTo(baseDue);
    assertThat(
            ledger
                .statement(account.getId(), 0, 25, Map.of())
                .lines()
                .getFirst()
                .transactionDebit())
        .isEqualByComparingTo("90");
    var initial = request();
    assertThat(clearance.evaluate(initial).isCleared()).isFalse();
    var capture =
        collections.capture(
            new CapturePayment(
                account.getId(),
                "QA",
                "Bank",
                "QA-REF-" + currency,
                PaymentChannel.BANK_TRANSFER,
                currency,
                new BigDecimal("90.00"),
                Instant.now().minusSeconds(5),
                "qa-paid-" + currency),
            maker);
    assertThat(clearance.evaluate(request()).isCleared()).isFalse();
    var paid =
        collections.decidePayment(
            capture.id(),
            "reconcile",
            new ControlledDecision("Verified", capture.version()),
            checker);
    assertThat(paid.receiptNumber()).isNotBlank();
    var partial =
        collections.allocate(
            paid.id(),
            new AllocatePayment(invoice.id(), new BigDecimal("30"), "Part payment", paid.version()),
            maker);
    var openInvoices =
        Map.of(
            "openOnly",
            "true",
            "lookup",
            "true",
            "accountId",
            account.getId().toString(),
            "currency",
            currency);
    assertThat(registers.page("invoices", 0, 25, openInvoices).items().getFirst())
        .containsEntry("outstandingAmount", new BigDecimal("60.00"));
    assertThat(
            registers
                .page("payments", 0, 25, Map.of("id", paid.id().toString()))
                .items()
                .getFirst())
        .containsEntry("availableAmount", new BigDecimal("60.00"));
    var rest =
        collections.allocate(
            paid.id(),
            new AllocatePayment(invoice.id(), new BigDecimal("60"), "Balance", paid.version()),
            maker);
    assertThat(partial.invoiceBaseAmount().add(rest.invoiceBaseAmount()))
        .isEqualByComparingTo(baseDue);
    assertThat(registers.page("invoices", 0, 25, openInvoices).items()).isEmpty();
    assertThat(ledger.totals().debit()).isEqualByComparingTo(otherDebits);
    assertThat(collections.baseBalance(account.getId())).isZero();
    assertThat(ledger.baseBalance(account.getId())).isZero();
    var extra =
        collections.capture(
            new CapturePayment(
                account.getId(),
                "QA",
                "Bank",
                "QA-EXTRA-" + currency,
                PaymentChannel.BANK_TRANSFER,
                currency,
                BigDecimal.ONE,
                Instant.now().minusSeconds(1),
                "qa-extra-" + currency),
            maker);
    var excess =
        collections.decidePayment(
            extra.id(), "reconcile", new ControlledDecision("Verified", extra.version()), checker);
    assertThatThrownBy(
            () ->
                collections.allocate(
                    excess.id(),
                    new AllocatePayment(
                        invoice.id(), BigDecimal.ONE, "Overpayment", excess.version()),
                    maker))
        .isInstanceOf(IllegalArgumentException.class);
    if (currency.equals("USD"))
      assertThatThrownBy(
              () ->
                  database.update(
                      """
        insert into student_payment_allocations(id,allocation_number,payment_id,invoice_id,
          transaction_currency_code,transaction_amount,base_currency_code,payment_base_amount,
          invoice_base_amount,realised_exchange_difference,allocated_by_user_id,allocated_at,
          allocation_reason,created_at,updated_at,version)
        values (gen_random_uuid(),'QA-OVER',?,?,'USD',1,'USD',1,1,0,?,now(),'Overpayment',now(),now(),0)
        """,
                      excess.id(),
                      invoice.id(),
                      maker))
          .hasMessageContaining("Payment allocation must match");
    var reviewer = UUID.randomUUID();
    collections.reversePayment(
        excess.id(), new ControlledDecision("Return excess", excess.version()), reviewer);
    assertThat(clearance.evaluate(initial).isCleared()).isFalse();
    assertThat(clearance.evaluate(request()).isCleared()).isTrue();
    var evidence = ledger.statement(account.getId(), 0, 25, Map.of()).latestClearance();
    assertThat(evidence.cleared()).isTrue();
    assertThat(evidence.outstandingBaseAmount()).isZero();
    assertThat(evidence.maximumOutstandingBaseAmount()).isZero();
    collections.reverseAllocation(
        partial.id(), new ControlledDecision("Wrong split", partial.version()), checker);
    assertThat(registers.page("invoices", 0, 25, openInvoices).items().getFirst())
        .containsEntry("outstandingAmount", new BigDecimal("30.00"));
    assertThat(ledger.baseBalance(account.getId())).isEqualByComparingTo(residualAfterReversal);
    assertThat(collections.baseBalance(account.getId()))
        .isEqualByComparingTo(residualAfterReversal);
    assertThat(clearance.evaluate(request()).isCleared())
        .isEqualTo(residualAfterReversal.signum() == 0);
    collections.reverseAllocation(
        rest.id(), new ControlledDecision("Wrong split", rest.version()), checker);
    collections.reversePayment(
        paid.id(), new ControlledDecision("Returned", paid.version()), reviewer);
    assertThat(clearance.evaluate(request()).isCleared()).isFalse();
  }
}
