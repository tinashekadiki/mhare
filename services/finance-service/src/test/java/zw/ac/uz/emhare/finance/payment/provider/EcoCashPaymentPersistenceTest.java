package zw.ac.uz.emhare.finance.payment.provider;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.math.BigDecimal;
import java.util.UUID;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.junit.jupiter.*;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import zw.ac.uz.emhare.finance.payment.FinanceApplicationPaymentService;
import zw.ac.uz.emhare.finance.payment.application.command.CreateApplicationPaymentReferenceCommand;

@org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
@Testcontainers
@org.springframework.test.context.ActiveProfiles("ecocash-uat")
@SpringBootTest(
    properties = {
      "spring.task.scheduling.enabled=false",
      "spring.rabbitmq.listener.simple.auto-startup=false",
      "emhare.payments.ecocash.username=fixture",
      "emhare.payments.ecocash.password=fixture",
      "emhare.payments.ecocash.merchant-code=fixture",
      "emhare.payments.ecocash.merchant-pin=fixture",
      "emhare.payments.ecocash.merchant-number=fixture",
      "emhare.payments.ecocash.terminal-id=fixture",
      "emhare.payments.ecocash.location=fixture",
      "emhare.payments.ecocash.super-merchant-name=fixture",
      "emhare.payments.ecocash.merchant-name=fixture"
    })
class EcoCashPaymentPersistenceTest {
  @Container
  static final PostgreSQLContainer postgres =
      new PostgreSQLContainer(DockerImageName.parse("postgres:18-alpine"));

  @org.junit.jupiter.api.io.TempDir static java.nio.file.Path keyDirectory;

  @DynamicPropertySource
  static void datasource(DynamicPropertyRegistry properties) {
    try {
      var keyFile = keyDirectory.resolve("test.key");
      java.nio.file.Files.write(keyFile, new java.security.SecureRandom().generateSeed(32));
      properties.add("emhare.payments.key-file", keyFile::toString);
    } catch (java.io.IOException failure) {
      throw new java.io.UncheckedIOException(failure);
    }
    properties.add("spring.datasource.url", postgres::getJdbcUrl);
    properties.add("spring.datasource.username", postgres::getUsername);
    properties.add("spring.datasource.password", postgres::getPassword);
  }

  @Autowired FinanceApplicationPaymentService finance;
  @Autowired EcoCashPayments mobile;
  @Autowired JdbcTemplate db;
  @Autowired zw.ac.uz.emhare.finance.collections.GovernedFinanceCollectionsService collections;
  @Autowired tools.jackson.databind.ObjectMapper mapper;
  @Autowired zw.ac.uz.emhare.finance.integration.ApplicationFeeReceiptStoredListener storedReceipts;

  @org.springframework.test.context.bean.override.mockito.MockitoSpyBean
  zw.ac.uz.emhare.common.security.permission.PortalAccessGuard portal;

  @MockitoBean EcoCashOnlinePayments provider;
  @MockitoBean PaymentConnectionTester connectionTester;

  @org.junit.jupiter.api.BeforeEach
  void establishTestedEcoCashFixture() {
    doReturn("APPLICANT").when(portal).portal(any());
    when(connectionTester.check(any(EcoCashSettings.class), eq(true)))
        .thenReturn(new PaymentConnectionResult("Enquiry", true, 200, "Status reply"));
    when(connectionTester.check(any(CbzIveriLiteProperties.class), eq(true)))
        .thenReturn(new PaymentConnectionResult("Enquiry", true, 200, "Status reply"));
    when(connectionTester.check(any(ZimSwitchSettings.class)))
        .thenReturn(new PaymentConnectionResult("Enquiry", true, 200, "Status reply"));
    if (!defaults.current().active().contains("ECOCASH")) activateTestedWallet();
  }

  @org.junit.jupiter.api.Test
  void staffCannotEnterLearnerPaymentSelfService() throws Exception {
    doReturn("ADMIN").when(portal).portal(any());
    mvc.perform(
            get("/api/finance/payment-methods").with(jwt().authorities(() -> "ROLE_system-admin")))
        .andExpect(status().isForbidden());
  }

  private ApplicationPaymentDefaultsService.Settings activateTestedWallet() {
    var tested = defaults.testConnection("ECOCASH", defaults.current().version());
    return defaults.update(java.util.Set.of("ECOCASH"), tested.version());
  }

  @Test
  @org.springframework.transaction.annotation.Transactional
  void requiresARestrictedSuccessfulTestForExactlyTheSavedConfiguration() throws Exception {
    String path = "/api/finance/defaults/payment-methods/ECOCASH/test-connection";
    var manager = jwt().authorities(() -> "PERM_FINANCE_PAYMENT_DEFAULTS_MANAGE");
    var original = defaults.current();
    var usd = java.util.Set.of("USD");
    var saved =
        defaults.updateMethod(
            "ECOCASH", usd, null, java.util.Map.of("password", "replacement"), original.version());
    assertThat(saved.active()).isEmpty();
    assertThat(saved.configured()).contains("ECOCASH");
    assertThat(saved.available()).isEmpty();
    assertThatThrownBy(() -> defaults.update(java.util.Set.of("ECOCASH"), saved.version()))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> defaults.testConnection("ECOCASH", original.version()))
        .isInstanceOf(IllegalStateException.class);
    assertThatThrownBy(() -> defaults.testConnection("ZIMSWITCH", saved.version()))
        .isInstanceOf(IllegalArgumentException.class);
    String body = "{\"version\":" + saved.version() + "}";
    mvc.perform(post(path).with(jwt()).contentType("application/json").content(body))
        .andExpect(status().isForbidden());
    when(connectionTester.check(any(EcoCashSettings.class), eq(true)))
        .thenReturn(new PaymentConnectionResult("Enquiry", false, 200, "Unexpected reply."));
    var response =
        mvc.perform(post(path).with(manager).contentType("application/json").content(body))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.testResult.httpStatus").value(200))
            .andExpect(jsonPath("$.testResult.passed").value(true))
            .andExpect(
                jsonPath("$.testResult.response")
                    .value(org.hamcrest.Matchers.containsString("connectivity only")))
            .andExpect(jsonPath("$.available[0]").value("ECOCASH"))
            .andExpect(jsonPath("$.active").isEmpty())
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat(response).doesNotContain("replacement", "fingerprint");
    var enabled = defaults.update(java.util.Set.of("ECOCASH"), defaults.current().version());
    var logo =
        defaults.updateMethod(
            "ECOCASH", usd, UUID.randomUUID(), java.util.Map.of(), enabled.version());
    assertThat(logo.active()).contains("ECOCASH");
    String catalogue = "/api/finance/payment-methods";
    mvc.perform(get(catalogue)).andExpect(status().isUnauthorized());
    mvc.perform(get(catalogue).with(jwt()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(1))
        .andExpect(jsonPath("$[0].code").value("ECOCASH"))
        .andExpect(jsonPath("$[0].currencies[0]").value("USD"))
        .andExpect(jsonPath("$[0].logoDocumentId").exists())
        .andExpect(jsonPath("$[0].connection").doesNotExist())
        .andExpect(jsonPath("$[0].configuredKeys").doesNotExist());
    when(connectionTester.check(any(EcoCashSettings.class), eq(true)))
        .thenReturn(new PaymentConnectionResult("Enquiry", false, 200, "Status reply"));
    var reachable = defaults.testConnection("ECOCASH", logo.version());
    assertThat(reachable.available()).contains("ECOCASH");
    assertThat(reachable.active()).contains("ECOCASH");
    when(connectionTester.check(any(EcoCashSettings.class), eq(true)))
        .thenReturn(new PaymentConnectionResult("Enquiry", false, 403, "Access denied."));
    var failed = defaults.testConnection("ECOCASH", reachable.version());
    assertThat(failed.available()).isEmpty();
    assertThat(failed.active()).isEmpty();
    mvc.perform(get(catalogue).with(jwt()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$").isEmpty());
    assertThat(defaults.mobileAvailable("USD")).isFalse();
    assertThatThrownBy(() -> defaults.update(java.util.Set.of("ECOCASH"), failed.version()))
        .isInstanceOf(IllegalArgumentException.class);
  }

  final UUID application = UUID.randomUUID(), user = UUID.randomUUID();

  @Autowired
  zw.ac.uz.emhare.finance.collections.infrastructure.persistence
          .AdmissionCorrectionFinanceEvidenceRepository
      correctionEvidence;

  @Test
  void verificationRequiresTheIdentifiedStudentAndPostedFinanceEvidence() {
    var student = UUID.randomUUID();
    var offer = UUID.randomUUID();
    var start = java.time.Instant.now().minusSeconds(60);
    var unchanged =
        new zw.ac.uz.emhare.common.admissions.AdmissionCorrectionEvidence(
            application, offer, student, "NO_CHANGE", null, start);
    assertThatThrownBy(() -> correctionEvidence.verify(unchanged))
        .isInstanceOf(IllegalStateException.class);
    String number = "R" + student.toString().substring(0, 8);
    UUID account = UUID.randomUUID();
    db.update(
        """
insert into student_finance_accounts(id,account_number,student_id,student_number,user_id,source_offer_id,primary_email,base_currency_code,status,opened_at,created_at,updated_at,version)
values(?,?,?,?,?,?,'finance-test@example.test','USD','ACTIVE',now(),now(),now(),0)
""",
        account,
        number,
        student,
        number,
        user,
        offer);
    assertThat(correctionEvidence.verify(unchanged)).isEqualTo(unchanged.verified(student));
    var captured =
        collections.capture(
            new zw.ac.uz.emhare.finance.collections.api.model.FinanceCollectionsApiModels
                .CapturePayment(
                account,
                "Test applicant",
                "BANK",
                "DEP-" + application,
                zw.ac.uz.emhare.finance.collections.domain.model.StudentAccountPayment
                    .PaymentChannel.BANK_TRANSFER,
                "USD",
                BigDecimal.TEN,
                java.time.Instant.now(),
                "deposit-" + application),
            user);
    var reviewer = UUID.randomUUID();
    var posted =
        collections.decidePayment(
            captured.id(),
            "reconcile",
            new zw.ac.uz.emhare.finance.collections.api.model.FinanceCollectionsApiModels
                .ControlledDecision("Confirmed bank deposit", captured.version()),
            reviewer);
    collections.reversePayment(
        posted.id(),
        new zw.ac.uz.emhare.finance.collections.api.model.FinanceCollectionsApiModels
            .ControlledDecision("Approved admission correction", posted.version()),
        UUID.randomUUID());
    var reversalId =
        db.queryForObject(
            "select id from student_payment_reversals where payment_id=?", UUID.class, posted.id());
    var reversal =
        new zw.ac.uz.emhare.common.admissions.AdmissionCorrectionEvidence(
            application, offer, student, "PAYMENT_REVERSAL", reversalId, start);
    assertThat(correctionEvidence.verify(reversal)).isEqualTo(reversal.verified(student));
    var stale =
        new zw.ac.uz.emhare.common.admissions.AdmissionCorrectionEvidence(
            application,
            offer,
            student,
            "PAYMENT_REVERSAL",
            reversalId,
            java.time.Instant.now().plusSeconds(60));
    assertThatThrownBy(() -> correctionEvidence.verify(stale))
        .isInstanceOf(IllegalStateException.class);
    for (var action : java.util.List.of("CREDIT_NOTE", "PAYMENT_REVERSAL", "UNKNOWN")) {
      var missing =
          new zw.ac.uz.emhare.common.admissions.AdmissionCorrectionEvidence(
              application, offer, student, action, UUID.randomUUID(), start);
      assertThatThrownBy(() -> correctionEvidence.verify(missing))
          .isInstanceOfAny(IllegalArgumentException.class, IllegalStateException.class);
    }
  }

  void fee(String currency) {
    finance.ensurePaymentReference(
        new CreateApplicationPaymentReferenceCommand(
            application, UUID.randomUUID(), user, new BigDecimal("20.00"), currency, true, null));
  }

  @Test
  void applicationRegisterCombinesProviderHistoryAndMasksMobileDetails() throws Exception {
    String path = "/api/finance/registers/applicationPayments";
    var reader = jwt().authorities(() -> "PERM_FINANCE_APPLICATION_PAYMENT_READ");
    fee("USD");
    var fee = finance.findApplicantPaymentReference(application, user);
    mvc.perform(get(path).with(jwt())).andExpect(status().isForbidden());
    mvc.perform(get(path).with(reader).param("search", fee.reference()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items[0].kind").value("Reference"))
        .andExpect(jsonPath("$.items[0].provider").value("Unassigned"))
        .andExpect(jsonPath("$.items[0].status").value("PENDING"));
    when(provider.initiate(any(), anyString())).thenReturn(EcoCashOnlinePayments.Result.pending());
    mobile.start(application, user, UUID.randomUUID(), "0771234567", "Test Applicant");
    var pending =
        mvc.perform(
                get(path)
                    .with(reader)
                    .param("queue", "RECONCILIATION")
                    .param("search", fee.reference()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.totalElements").value(1))
            .andExpect(jsonPath("$.items[0].phoneEnding").value("4567"))
            .andExpect(jsonPath("$.items[0].provider").value("EcoCash"))
            .andExpect(jsonPath("$.items[0].ecoCashAttemptId").isNotEmpty())
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat(pending).doesNotContain("771234567", "subscriber", "fingerprint");
    when(provider.lookup(any()))
        .thenReturn(new EcoCashOnlinePayments.Result("CONFIRMED", "ECO-" + application));
    mobile.check(application, user);
    mvc.perform(get(path).with(reader).param("search", fee.reference()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.totalElements").value(1))
        .andExpect(jsonPath("$.items[0].kind").value("Payment"))
        .andExpect(jsonPath("$.items[0].status").value("CONFIRMED"))
        .andExpect(jsonPath("$.items[0].feeStatus").value("PAID"))
        .andExpect(jsonPath("$.items[0].phoneEnding").value("4567"))
        .andExpect(jsonPath("$.items[0].receiptNumber").isNotEmpty())
        .andExpect(jsonPath("$.items[0].ecoCashAttemptId").isEmpty());
    for (String providerCode : java.util.List.of("CBZ_IVERI_LITE", "ZIMSWITCH")) {
      db.update(
          """
insert into application_payment_provider_attempts
(id,payment_reference_id,source_application_id,provider_code,merchant_trace,merchant_reference,
 return_nonce_hash,transaction_currency_code,transaction_amount,gateway_url,status,expires_at,
 created_at,updated_at,version)
values (?,?,?,?,?,?,'private','USD',20,'private','FAILED',now(),now(),now(),0)
""",
          UUID.randomUUID(),
          fee.id(),
          application,
          providerCode,
          UUID.randomUUID().toString(),
          fee.reference() + "/" + providerCode);
    }
    for (int page = 0; page < 3; page++) {
      mvc.perform(
              get(path)
                  .with(reader)
                  .param("page", String.valueOf(page))
                  .param("size", "1")
                  .param("search", fee.reference())
                  .param("filter.status", "failed")
                  .param("sort", "provider")
                  .param("direction", "desc")
                  .param("queue", "ATTEMPTS"))
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.totalElements").value(2))
          .andExpect(
              page == 2
                  ? jsonPath("$.items").isEmpty()
                  : jsonPath("$.items[0].provider").value(page == 0 ? "ZimSwitch" : "CBZ iVeri"));
    }
    mvc.perform(
            get(path)
                .with(reader)
                .param("filter.provider", "iveri")
                .param("search", fee.reference()))
        .andExpect(jsonPath("$.totalElements").value(1));
    for (String param : java.util.List.of("sort", "filter.secret", "queue", "size")) {
      mvc.perform(get(path).with(reader).param(param, "101")).andExpect(status().isBadRequest());
    }
  }

  @Test
  void applicationRegisterIncludesBankPaymentsWithoutAnOnlineAttempt() throws Exception {
    fee("ZWG");
    finance.confirmReconciledPayment(
        new zw.ac.uz.emhare.finance.payment.application.command.ConfirmApplicationPaymentCommand(
            application,
            "BANK_TRANSFER",
            "STMT-" + application,
            new BigDecimal("20"),
            "ZWG",
            java.time.Instant.now(),
            "bank-" + application));
    mvc.perform(
            get("/api/finance/registers/applicationPayments")
                .with(jwt().authorities(() -> "PERM_FINANCE_APPLICATION_PAYMENT_READ"))
                .param("queue", "PAYMENTS")
                .param("search", "STMT-" + application)
                .param("filter.providerCode", "BANK_TRANSFER"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.totalElements").value(1))
        .andExpect(jsonPath("$.items[0].provider").value("Bank transfer"))
        .andExpect(jsonPath("$.items[0].ratingStatus").value("UNRATED"))
        .andExpect(jsonPath("$.items[0].baseAmount").isEmpty());
  }

  @Test
  void concurrentInitiationPersistsOneChargeAndRepeatedEnquiryPostsOneReceipt() throws Exception {
    fee("USD");
    var started = new CountDownLatch(1);
    var resume = new CountDownLatch(1);
    when(provider.initiate(any(), anyString()))
        .thenAnswer(
            inv -> {
              started.countDown();
              if (!resume.await(10, TimeUnit.SECONDS))
                throw new AssertionError("Concurrent request stalled");
              return EcoCashOnlinePayments.Result.pending();
            });
    try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
      var first =
          pool.submit(
              () ->
                  mobile.start(
                      application, user, UUID.randomUUID(), "0771234567", "Test Applicant"));
      try {
        assertThat(started.await(10, TimeUnit.SECONDS)).isTrue();
        assertThat(
                mobile
                    .start(application, user, UUID.randomUUID(), "0770000000", "Test Applicant")
                    .phoneEnding())
            .isEqualTo("4567");
      } finally {
        resume.countDown();
      }
      assertThat(first.get(10, TimeUnit.SECONDS).state()).isEqualTo("PENDING");
    }
    verify(provider, times(1)).initiate(any(), anyString());
    when(provider.lookup(any()))
        .thenReturn(new EcoCashOnlinePayments.Result("CONFIRMED", "ECO-" + application));
    assertThat(mobile.check(application, user).state()).isEqualTo("CONFIRMED");
    assertThat(mobile.check(application, user).state()).isEqualTo("CONFIRMED");
    verify(provider, times(1)).lookup(any());
    assertThat(finance.findApplicantPaymentReference(application, user).workflowCleared()).isTrue();
    assertThat(
            db.queryForObject(
                "select count(*) from finance_receipts r join application_payments p on"
                    + " p.id=r.application_payment_id where p.source_application_id=?",
                Integer.class,
                application))
        .isEqualTo(1);
    assertThatThrownBy(() -> mobile.check(application, UUID.randomUUID()))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void storedReceiptEventLinksTheOriginalPaymentOnceAndOnlyItsOwnerCanRequestIt() {
    fee("USD");
    var paidAt = java.time.Instant.now();
    finance.confirmReconciledPayment(
        new zw.ac.uz.emhare.finance.payment.application.command.ConfirmApplicationPaymentCommand(
            application,
            "BANK_TRANSFER",
            "STMT-" + application,
            new BigDecimal("20"),
            "USD",
            paidAt,
            "bank-" + application));
    var pending = finance.requestReceipt(application, user);
    assertThat(pending.status()).isEqualTo("PENDING_GENERATION");
    var receiptId =
        db.queryForObject(
            "select id from finance_receipts where receipt_number=?",
            UUID.class,
            pending.receiptNumber());
    var documentId = UUID.randomUUID();
    var stored =
        new zw.ac.uz.emhare.common.messaging.ApplicationFeeReceiptStored(
            UUID.randomUUID(), 1, receiptId, pending.receiptNumber(), documentId, paidAt);
    var message = new org.springframework.amqp.core.Message(mapper.writeValueAsBytes(stored));
    storedReceipts.receive(message);
    storedReceipts.receive(message);
    var issued = finance.requestReceipt(application, user);
    assertThat(issued.receiptNumber()).isEqualTo(pending.receiptNumber());
    assertThat(issued.status()).isEqualTo("ISSUED");
    assertThat(issued.documentId()).isEqualTo(documentId);
    assertThatThrownBy(() -> finance.requestReceipt(application, UUID.randomUUID()))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void rejectedAttemptCanOnlyBeReplacedByFreshConsentAndUnratedPaymentStaysUncleared() {
    fee("ZWG");
    UUID first = UUID.randomUUID();
    when(provider.initiate(any(), anyString()))
        .thenReturn(
            new EcoCashOnlinePayments.Result("FAILED", null),
            new EcoCashOnlinePayments.Result("CONFIRMED", "ECO-" + application));
    assertThat(mobile.start(application, user, first, "0771234567", "Test Applicant").state())
        .isEqualTo("FAILED");
    assertThat(mobile.start(application, user, first, "0771234567", "Test Applicant").state())
        .isEqualTo("FAILED");
    assertThat(
            mobile
                .start(application, user, UUID.randomUUID(), "0771234567", "Test Applicant")
                .state())
        .isEqualTo("CONFIRMED");
    var paid = finance.findApplicantPaymentReference(application, user);
    assertThat(paid.workflowCleared()).isFalse();
    assertThat(paid.baseAmountDue()).isNull();
    assertThat(paid.ratingStatus()).isEqualTo("UNRATED");
    verify(provider, times(2)).initiate(any(), anyString());
    assertThat(finance.findByReferenceCode(paid.reference() + "/1").applicationId())
        .isEqualTo(application);
    assertThatThrownBy(() -> finance.findByReferenceCode(paid.reference() + "/2"))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void failedLookupClosesOnlyTheAttemptWithoutPostingOrChargingAgain() {
    fee("USD");
    UUID requestId = UUID.randomUUID();
    when(provider.initiate(any(), anyString())).thenReturn(EcoCashOnlinePayments.Result.pending());
    when(provider.lookup(any()))
        .thenReturn(new EcoCashOnlinePayments.Result("FAILED", "ECO-" + application));
    mobile.start(application, user, requestId, "0771234567", "Test Applicant");
    var reference = finance.findApplicantPaymentReference(application, user).reference();
    var attempt =
        mobile.awaitingReconciliation(0, 25, java.util.Map.of("search", reference)).items().stream()
            .filter(item -> item.reference().equals(reference))
            .findFirst()
            .orElseThrow();
    assertThat(mobile.checkForAccounts(attempt.id()).state()).isEqualTo("FAILED");
    assertThat(mobile.checkForAccounts(attempt.id()).state()).isEqualTo("FAILED");
    assertThat(mobile.start(application, user, requestId, "0771234567", "Test Applicant").state())
        .isEqualTo("FAILED");
    assertThat(finance.findApplicantPaymentReference(application, user).workflowCleared())
        .isFalse();
    verify(provider, times(1)).initiate(any(), anyString());
    verify(provider, times(1)).lookup(any());
  }

  @Test
  void verifiedPauseKeepsTheAttemptLockedAndRespectsAnyExistingProviderReference() {
    fee("USD");
    when(provider.initiate(any(), anyString())).thenReturn(EcoCashOnlinePayments.Result.hold());
    var paused = new EcoCashOnlinePayments.Result("PENDING", null, true);
    when(provider.lookup(any()))
        .thenReturn(
            EcoCashOnlinePayments.Result.pending(),
            paused,
            new EcoCashOnlinePayments.Result("RECONCILIATION_REQUIRED", "ECO-" + application),
            paused);
    mobile.start(application, user, UUID.randomUUID(), "0771234567", "Test Applicant");
    assertThat(mobile.check(application, user).state()).isEqualTo("RECONCILIATION_REQUIRED");
    assertThat(mobile.check(application, user).state()).isEqualTo("PENDING");
    assertThat(
            mobile
                .start(application, user, UUID.randomUUID(), "0771234567", "Test Applicant")
                .state())
        .isEqualTo("PENDING");
    assertThat(mobile.check(application, user).state()).isEqualTo("RECONCILIATION_REQUIRED");
    assertThat(mobile.check(application, user).state()).isEqualTo("RECONCILIATION_REQUIRED");
    assertThat(finance.findApplicantPaymentReference(application, user).workflowCleared())
        .isFalse();
    verify(provider, times(1)).initiate(any(), anyString());
  }

  @Test
  void laterVerifiedChargeCanReconcileAHeldUnpaidAttempt() {
    fee("USD");
    when(provider.initiate(any(), anyString())).thenReturn(EcoCashOnlinePayments.Result.hold());
    when(provider.lookup(any()))
        .thenReturn(new EcoCashOnlinePayments.Result("CONFIRMED", "ECO-" + application));
    assertThat(
            mobile
                .start(application, user, UUID.randomUUID(), "0771234567", "Test Applicant")
                .state())
        .isEqualTo("RECONCILIATION_REQUIRED");
    assertThat(mobile.check(application, user).state()).isEqualTo("CONFIRMED");
    assertThat(finance.findApplicantPaymentReference(application, user).workflowCleared()).isTrue();
    verify(provider, times(1)).initiate(any(), anyString());
  }

  @Test
  void reviewClosesHistoricBankSettlementsAndKeepsTheirAuditTrail() throws Exception {
    fee("USD");
    var fee = finance.findApplicantPaymentReference(application, user);
    when(provider.initiate(any(), anyString())).thenReturn(EcoCashOnlinePayments.Result.pending());
    mobile.start(application, user, UUID.randomUUID(), "0771234567", "Test Applicant");
    finance.confirmReconciledPayment(
        new zw.ac.uz.emhare.finance.payment.application.command.ConfirmApplicationPaymentCommand(
            application,
            "BANK_TRANSFER",
            "BANK-" + application,
            new BigDecimal("20"),
            "USD",
            java.time.Instant.now(),
            "event"));
    // Simulate a pending row from the prior release on an already settled fee.
    db.update(
        "update ecocash_payment_attempts set state='PENDING' where payment_reference_id=?",
        fee.id());
    finance.reviewClosedFees();
    finance.reviewClosedFees();
    assertThat(mobile.status(application, user).state()).isEqualTo("PAID_ELSEWHERE");
    var reader = jwt().authorities(() -> "PERM_FINANCE_APPLICATION_PAYMENT_READ");
    String path = "/api/finance/registers/applicationPayments";
    mvc.perform(
            get(path)
                .with(reader)
                .param("queue", "RECONCILIATION")
                .param("search", fee.reference()))
        .andExpect(jsonPath("$.totalElements").value(0));
    mvc.perform(get(path).with(reader).param("queue", "ATTEMPTS").param("search", fee.reference()))
        .andExpect(jsonPath("$.totalElements").value(1))
        .andExpect(jsonPath("$.items[0].status").value("PAID_ELSEWHERE"))
        .andExpect(jsonPath("$.items[0].feeStatus").value("PAID"));
    assertThat(
            db.queryForObject(
                "select count(*) from ecocash_payment_attempts_aud where payment_reference_id=? and"
                    + " state='PAID_ELSEWHERE'",
                Integer.class,
                fee.id()))
        .isGreaterThanOrEqualTo(2);
    verify(provider, never()).lookup(any());
  }

  @Test
  void expiredUnpaidAttemptNeedsReviewEvenWhenTheWalletStillReportsPaused() {
    fee("USD");
    var fee = finance.findApplicantPaymentReference(application, user);
    when(provider.initiate(any(), anyString())).thenReturn(EcoCashOnlinePayments.Result.pending());
    mobile.start(application, user, UUID.randomUUID(), "0771234567", "Test Applicant");
    finance.reviewClosedFees();
    assertThat(mobile.status(application, user).state()).isEqualTo("PENDING");
    db.update(
        "update application_payment_references set expires_at=now()-interval '1 minute' where id=?",
        fee.id());
    finance.reviewClosedFees();
    assertThat(mobile.status(application, user).state()).isEqualTo("RECONCILIATION_REQUIRED");
    when(provider.lookup(any()))
        .thenReturn(new EcoCashOnlinePayments.Result("PENDING", null, true));
    assertThat(mobile.check(application, user).state()).isEqualTo("RECONCILIATION_REQUIRED");
    assertThat(
            mobile
                .start(application, user, UUID.randomUUID(), "0771234567", "Test Applicant")
                .state())
        .isEqualTo("RECONCILIATION_REQUIRED");
    verify(provider, times(1)).initiate(any(), anyString());
  }

  @Test
  void existingWalletEvidenceGoesToReviewWhenBankPaymentArrives() {
    fee("USD");
    when(provider.initiate(any(), anyString()))
        .thenReturn(new EcoCashOnlinePayments.Result("PENDING", "ECO-" + application));
    mobile.start(application, user, UUID.randomUUID(), "0771234567", "Test Applicant");
    finance.confirmReconciledPayment(
        new zw.ac.uz.emhare.finance.payment.application.command.ConfirmApplicationPaymentCommand(
            application,
            "BANK_TRANSFER",
            "BANK-" + application,
            new BigDecimal("20"),
            "USD",
            java.time.Instant.now(),
            "event"));
    assertThat(mobile.status(application, user).state()).isEqualTo("RECONCILIATION_REQUIRED");
    finance.reviewClosedFees();
    assertThat(mobile.status(application, user).state()).isEqualTo("RECONCILIATION_REQUIRED");
  }

  @Test
  void aDelayedPauseCannotOverwriteATerminalResponse() {
    fee("USD");
    when(provider.initiate(any(), anyString())).thenReturn(EcoCashOnlinePayments.Result.pending());
    mobile.start(application, user, UUID.randomUUID(), "0771234567", "Test Applicant");
    when(provider.lookup(any()))
        .thenAnswer(
            call -> {
              var attempt =
                  call.getArgument(
                      0, zw.ac.uz.emhare.finance.payment.domain.model.EcoCashAttempt.class);
              db.update(
                  "update ecocash_payment_attempts set state='FAILED',version=version+1 where id=?",
                  attempt.getId());
              return EcoCashOnlinePayments.Result.pending();
            });
    assertThat(mobile.check(application, user).state()).isEqualTo("FAILED");
  }

  private UUID ageWallet() {
    fee("USD");
    when(provider.initiate(any(), anyString())).thenReturn(EcoCashOnlinePayments.Result.pending());
    mobile.start(application, user, UUID.randomUUID(), "0771234567", "Test Applicant");
    var fee = finance.findApplicantPaymentReference(application, user);
    return db.queryForObject(
        "update ecocash_payment_attempts set created_at=now()-interval '71 seconds' where"
            + " payment_reference_id=? returning id",
        UUID.class,
        fee.id());
  }

  @Test
  void timeoutIsNotADeclineAndCannotBeResetByAnotherPausedReply() {
    var id = ageWallet();
    assertThat(mobile.status(application, user).state()).isEqualTo("TIMEOUT");
    when(provider.lookup(any()))
        .thenReturn(new EcoCashOnlinePayments.Result("PENDING", null, true));
    assertThat(mobile.checkForAccounts(id).state()).isEqualTo("TIMEOUT");
    assertThat(
            mobile
                .start(application, user, UUID.randomUUID(), "0771234567", "Test Applicant")
                .state())
        .isEqualTo("TIMEOUT");
    verify(provider, times(1)).initiate(any(), anyString());
  }

  @Test
  void timeoutSurvivesLeavingThePageAndRetryRequiresFreshMatchedEvidence() {
    var id = ageWallet();
    mobile.expirePrompts();
    assertThat(
            db.queryForObject(
                "select state from ecocash_payment_attempts where id=?", String.class, id))
        .isEqualTo("TIMEOUT");
    assertThat(mobile.status(application, user).remainingMillis()).isZero();
    assertThat(
            mobile
                .start(
                    application,
                    user,
                    UUID.randomUUID(),
                    "0771234567",
                    "Test Applicant",
                    UUID.randomUUID())
                .state())
        .isEqualTo("TIMEOUT");
    verify(provider, never()).lookup(any());
    when(provider.lookup(any()))
        .thenReturn(
            EcoCashOnlinePayments.Result.pending(),
            new EcoCashOnlinePayments.Result("PENDING", null, true));
    assertThatThrownBy(
            () ->
                mobile.start(
                    application, user, UUID.randomUUID(), "0771234567", "Test Applicant", id))
        .isInstanceOf(IllegalStateException.class);
    verify(provider, times(1)).initiate(any(), anyString());
    UUID retry = UUID.randomUUID();
    var active = mobile.start(application, user, retry, "0771234567", "Test Applicant", id);
    assertThat(active.state()).isEqualTo("PENDING");
    assertThat(active.remainingMillis()).isBetween(1L, 70000L);
    assertThat(active.attemptId()).isNotEqualTo(id);
    assertThat(
            mobile.start(application, user, retry, "0771234567", "Test Applicant", id).attemptId())
        .isEqualTo(active.attemptId());
    when(provider.lookup(any()))
        .thenReturn(new EcoCashOnlinePayments.Result("CONFIRMED", "LATE-" + application));
    assertThat(mobile.checkForAccounts(id).state()).isEqualTo("CONFIRMED");
    assertThat(mobile.status(application, user).state()).isEqualTo("PAID_ELSEWHERE");
    when(provider.lookup(any()))
        .thenReturn(new EcoCashOnlinePayments.Result("CONFIRMED", "SECOND-" + application));
    assertThat(mobile.checkForAccounts(active.attemptId()).state())
        .isEqualTo("RECONCILIATION_REQUIRED");
    assertThat(
            db.queryForObject(
                "select count(*) from application_payments where source_application_id=?",
                Integer.class,
                application))
        .isOne();
    verify(provider, times(2)).initiate(any(), anyString());
  }

  @Test
  void retriesCannotBypassEarlierProviderEvidenceOrAnActivePrompt() {
    fee("USD");
    assertThat(
            mobile
                .start(
                    application,
                    user,
                    UUID.randomUUID(),
                    "0771234567",
                    "Test Applicant",
                    UUID.randomUUID())
                .attemptId())
        .isNull();
    when(provider.initiate(any(), anyString())).thenReturn(EcoCashOnlinePayments.Result.pending());
    var id =
        mobile
            .start(application, user, UUID.randomUUID(), "0771234567", "Test Applicant")
            .attemptId();
    assertThat(
            mobile
                .start(application, user, UUID.randomUUID(), "0771234567", "Test Applicant", id)
                .state())
        .isEqualTo("PENDING");
    verify(provider, never()).lookup(any());
    db.update(
        "update ecocash_payment_attempts set created_at=now()-interval '71 seconds',"
            + " provider_reference=? where id=?",
        "UNCLEAR-" + application,
        id);
    when(provider.lookup(any()))
        .thenReturn(new EcoCashOnlinePayments.Result("PENDING", null, true));
    assertThatThrownBy(
            () ->
                mobile.start(
                    application, user, UUID.randomUUID(), "0771234567", "Test Applicant", id))
        .isInstanceOf(IllegalStateException.class);
    verify(provider, times(1)).initiate(any(), anyString());
  }

  @Test
  void earlierReconciliationHoldBlocksRetryOfNewerTimeout() {
    var id = ageWallet();
    when(provider.lookup(any()))
        .thenReturn(new EcoCashOnlinePayments.Result("PENDING", null, true));
    var retry =
        mobile
            .start(application, user, UUID.randomUUID(), "0771234567", "Test Applicant", id)
            .attemptId();
    db.update(
        "update ecocash_payment_attempts set created_at=now()-interval '70 seconds' where id=?",
        retry);
    db.update("update ecocash_payment_attempts set state='RECONCILIATION_REQUIRED' where id=?", id);
    assertThatThrownBy(
            () ->
                mobile.start(
                    application, user, UUID.randomUUID(), "0771234567", "Test Applicant", retry))
        .isInstanceOf(IllegalStateException.class);
    verify(provider, times(2)).initiate(any(), anyString());
  }

  @Test
  void aLateConfirmationDuringRetryPreventsAnotherCharge() {
    var id = ageWallet();
    when(provider.lookup(any()))
        .thenReturn(new EcoCashOnlinePayments.Result("CONFIRMED", "ECO-" + application));
    assertThat(
            mobile
                .start(application, user, UUID.randomUUID(), "0771234567", "Test Applicant", id)
                .state())
        .isEqualTo("CONFIRMED");
    verify(provider, times(1)).initiate(any(), anyString());
  }

  @Test
  void verifiedOtherPaymentClosesTimedOutPrompt() {
    var id = ageWallet();
    mobile.expirePrompts();
    finance.confirmReconciledPayment(
        new zw.ac.uz.emhare.finance.payment.application.command.ConfirmApplicationPaymentCommand(
            application,
            "BANK_TRANSFER",
            "BANK-" + application,
            new BigDecimal("20"),
            "USD",
            java.time.Instant.now(),
            "bank"));
    assertThat(mobile.status(application, user).state()).isEqualTo("PAID_ELSEWHERE");
    verify(provider, never()).lookup(any());
  }

  @Test
  void otherPayerAndCrossChannelSettlementStayProtected() {
    fee("USD");
    assertThatThrownBy(
            () ->
                mobile.start(
                    application,
                    UUID.randomUUID(),
                    UUID.randomUUID(),
                    "0771234567",
                    "Test Applicant"))
        .isInstanceOf(IllegalArgumentException.class);
    when(provider.initiate(any(), anyString())).thenReturn(EcoCashOnlinePayments.Result.pending());
    mobile.start(application, user, UUID.randomUUID(), "0771234567", "Test Applicant");
    String reference = finance.findApplicantPaymentReference(application, user).reference();
    assertThat(finance.findByReferenceCode("  " + reference.toLowerCase() + "  ").applicationId())
        .isEqualTo(application);
    var pending =
        mobile
            .awaitingReconciliation(
                0,
                25,
                java.util.Map.of(
                    "search",
                    reference,
                    "sort",
                    "amount",
                    "direction",
                    "desc",
                    "filter.phoneEnding",
                    "4567"))
            .items()
            .stream()
            .filter(row -> row.reference().equals(reference))
            .findFirst()
            .orElseThrow();
    assertThat(pending.phoneEnding()).isEqualTo("4567");
    finance.confirmReconciledPayment(
        new zw.ac.uz.emhare.finance.payment.application.command.ConfirmApplicationPaymentCommand(
            application,
            "BANK",
            "BANK-" + application,
            new BigDecimal("20"),
            "USD",
            java.time.Instant.now(),
            "bank-event"));
    assertThat(mobile.status(application, user).state()).isEqualTo("PAID_ELSEWHERE");
    assertThat(mobile.awaitingReconciliation(0, 25, java.util.Map.of("search", reference)).items())
        .isEmpty();
    assertThat(mobile.check(application, user).state()).isEqualTo("PAID_ELSEWHERE");
    verify(provider, never()).lookup(any());
    when(provider.lookup(any()))
        .thenReturn(
            EcoCashOnlinePayments.Result.pending(),
            new EcoCashOnlinePayments.Result("FAILED", "decline"),
            new EcoCashOnlinePayments.Result("CONFIRMED", "ECO-" + application),
            EcoCashOnlinePayments.Result.pending(),
            new EcoCashOnlinePayments.Result("FAILED", "other"));
    mobile.verifyNotification(pending.correlator());
    assertThat(mobile.status(application, user).state()).isEqualTo("PAID_ELSEWHERE");
    assertThat(mobile.checkForAccounts(pending.id()).state()).isEqualTo("PAID_ELSEWHERE");
    mobile.verifyNotification(pending.correlator());
    assertThat(mobile.status(application, user).state()).isEqualTo("RECONCILIATION_REQUIRED");
    assertThat(mobile.checkForAccounts(pending.id()).state()).isEqualTo("RECONCILIATION_REQUIRED");
    assertThat(mobile.checkForAccounts(pending.id()).state()).isEqualTo("RECONCILIATION_REQUIRED");
    assertThat(
            mobile
                .awaitingReconciliation(
                    0, 25, java.util.Map.of("filter.state", "PENDING", "search", reference))
                .items())
        .isEmpty();
    assertThat(mobile.awaitingReconciliation(0, 25, java.util.Map.of()).items())
        .anySatisfy(
            held -> {
              assertThat(held.id()).isEqualTo(pending.id());
              assertThat(held.providerReference()).isEqualTo("ECO-" + application);
            });
    verify(provider, times(1)).initiate(any(), anyString());
    assertThat(
            db.queryForObject(
                "select count(*) from application_payments where source_application_id=?",
                Integer.class,
                application))
        .isEqualTo(1);
  }

  @Autowired ApplicationPaymentDefaultsService defaults;

  @Test
  void defaultsEnforceConfigurationAndCanDisableEvenConfiguredProviders() {
    var original = defaults.current();
    assertThat(original.available()).containsExactly("ECOCASH");
    assertThat(original.active()).containsExactly("ECOCASH");
    for (String method : java.util.List.of("IVERI", "ZIMSWITCH", "OTHER")) {
      assertThatThrownBy(() -> defaults.update(java.util.Set.of(method), original.version()))
          .isInstanceOf(IllegalArgumentException.class);
    }
    fee("USD");
    var disabled = defaults.update(java.util.Set.of(), original.version());
    try {
      assertThat(disabled.active()).isEmpty();
      assertThat(mobile.status(application, user).available()).isFalse();
      assertThatThrownBy(() -> defaults.update(java.util.Set.of("ECOCASH"), original.version()))
          .isInstanceOf(IllegalStateException.class);
    } finally {
      defaults.update(java.util.Set.of("ECOCASH"), disabled.version());
    }
    assertThat(mobile.status(application, user).available()).isTrue();
    assertThat(
            db.queryForObject(
                "select count(*) from application_payment_defaults_aud", Integer.class))
        .isGreaterThanOrEqualTo(2);
  }

  @Autowired org.springframework.test.web.servlet.MockMvc mvc;

  @Test
  void onlyFinanceManagersCanChooseReadyMethods() throws Exception {
    String path = "/api/finance/defaults/payment-methods";
    var manager = jwt().authorities(() -> "PERM_FINANCE_PAYMENT_DEFAULTS_MANAGE");
    mvc.perform(get(path).with(jwt())).andExpect(status().isForbidden());
    mvc.perform(get(path).with(manager))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.available[0]").value("ECOCASH"));
    String body = "{\"active\":[\"ECOCASH\"],\"version\":" + defaults.current().version() + "}";
    mvc.perform(put(path).with(jwt()).contentType("application/json").content(body))
        .andExpect(status().isForbidden());
    mvc.perform(
            put(path)
                .with(manager)
                .contentType("application/json")
                .content(body.replace("ECOCASH", "ZIMSWITCH")))
        .andExpect(status().isBadRequest());
    mvc.perform(put(path).with(manager).contentType("application/json").content(body))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.active[0]").value("ECOCASH"));
  }

  @Test
  @org.springframework.transaction.annotation.Transactional
  void persistsOnlyProtectedKeysAndRestrictsFeeCurrencies() throws Exception {
    String path = "/api/finance/defaults/payment-methods";
    var manager = jwt().authorities(() -> "PERM_FINANCE_PAYMENT_DEFAULTS_MANAGE");
    var logo = UUID.randomUUID();
    long version = defaults.current().version();
    String update =
        """
{"version":%d,"logoDocumentId":"%s","currencies":["USD"],"credentials":{"password":"synthetic-one","merchantPin":"synthetic-pin"}}
"""
            .formatted(version, logo);
    mvc.perform(put(path + "/ECOCASH").with(jwt()).contentType("application/json").content(update))
        .andExpect(status().isForbidden());
    for (String invalid :
        java.util.List.of(update.replace("password", "baseUrl"), update.replace("USD", "EUR"))) {
      mvc.perform(
              put(path + "/ECOCASH").with(manager).contentType("application/json").content(invalid))
          .andExpect(status().isBadRequest());
    }
    mvc.perform(
            put(path + "/ZIMSWITCH").with(manager).contentType("application/json").content(update))
        .andExpect(status().isBadRequest());
    var result =
        mvc.perform(
                put(path + "/ECOCASH")
                    .with(manager)
                    .contentType("application/json")
                    .content(update))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.methods.ECOCASH.logoDocumentId").value(logo.toString()))
            .andExpect(jsonPath("$.methods.ECOCASH.currencies[0]").value("USD"))
            .andReturn();
    assertThat(result.getResponse().getContentAsString())
        .doesNotContain("synthetic-one", "synthetic-pin");
    assertThat(
            db.queryForObject(
                "select ecocash_credentials from application_payment_defaults", String.class))
        .isNotBlank()
        .doesNotContain("synthetic-");
    assertThat(defaults.mobileSettings().password()).isEqualTo("synthetic-one");
    assertThat(defaults.mobileAvailable("USD")).isFalse();
    activateTestedWallet();
    assertThat(defaults.mobileAvailable("ZWG")).isFalse();
    assertThat(defaults.mobileAvailable("USD")).isTrue();
    String replacement =
        update
            .replace("synthetic-one", "synthetic-two")
            .replace(",\"merchantPin\":\"synthetic-pin\"", "")
            .replace("\"version\":" + version, "\"version\":" + defaults.current().version());
    mvc.perform(
            put(path + "/ECOCASH")
                .with(manager)
                .contentType("application/json")
                .content(replacement))
        .andExpect(status().isOk());
    assertThat(defaults.mobileSettings().password()).isEqualTo("synthetic-two");
    assertThat(defaults.mobileSettings().merchantPin()).isEqualTo("synthetic-pin");
  }

  @Test
  @org.springframework.transaction.annotation.Transactional
  void onlyPublishesEligibleMethodLogosAndKeepsCredentialsOffApplicantResponses() throws Exception {
    var logo = UUID.randomUUID();
    var cardLogo = UUID.randomUUID();
    var switchLogo = UUID.randomUUID();
    var empty = java.util.Map.<String, String>of();
    long original = defaults.current().version();
    defaults.updateMethod("ZIMSWITCH", java.util.Set.of(), switchLogo, empty, original);
    assertThat(defaults.current().methods().get("ZIMSWITCH").logoDocumentId())
        .isEqualTo(switchLogo);
    assertThatThrownBy(
            () -> defaults.updateMethod("IVERI", java.util.Set.of(), cardLogo, empty, original))
        .isInstanceOf(IllegalStateException.class);
    var card =
        defaults.updateMethod(
            "IVERI",
            java.util.Set.of("USD"),
            cardLogo,
            java.util.Map.of(
                "applicationId", UUID.randomUUID().toString(), "sharedSecret", "example-value"),
            defaults.current().version());
    assertThat(card.methods().get("IVERI").configuredKeys())
        .containsExactlyInAnyOrder("applicationId", "sharedSecret");
    assertThat(card.available()).doesNotContain("IVERI");
    assertThat(defaults.cardSettings().toString()).doesNotContain("example-value");
    var next =
        defaults.updateMethod("ECOCASH", java.util.Set.of("USD"), logo, empty, card.version());
    next = activateTestedWallet();
    assertThat(defaults.logos(true, true))
        .containsEntry("IVERI", cardLogo)
        .containsEntry("ECOCASH", logo);
    assertThat(defaults.logos(false, false)).isEmpty();
    var principal = jwt().jwt(token -> token.subject(user.toString()));
    String body =
        """
{"applicationId":"%s","applicantUserId":"%s","amountDue":20,"currencyCode":"USD","requiredForSubmission":true,"applicationNumber":"A2712345"}
"""
            .formatted(application, UUID.randomUUID());
    mvc.perform(
            post("/internal/finance/application-payment-references")
                .with(principal)
                .contentType("application/json")
                .content(body))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.reference").value("A2712345"));
    String path =
        "/api/finance/application-payment-references/by-application/"
            + application
            + "/payment-options";
    mvc.perform(get(path).with(principal))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.logos.ECOCASH").value(logo.toString()))
        .andExpect(jsonPath("$.logos.IVERI").doesNotExist())
        .andExpect(jsonPath("$.credentials").doesNotExist());
    var off = defaults.updateMethod("ECOCASH", java.util.Set.of(), logo, empty, next.version());
    assertThat(off.active()).isEmpty();
    assertThat(off.available()).isEmpty();
    mvc.perform(get(path).with(principal))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.logos").isEmpty());
  }

  @Test
  void refusesInvalidMerchantSettings() {
    long version = defaults.current().version();
    for (String invalid : java.util.List.of("", "a".repeat(1025), "value\n", "bad-uuid")) {
      assertThatThrownBy(
              () ->
                  defaults.updateMethod(
                      "IVERI",
                      java.util.Set.of(),
                      null,
                      java.util.Map.of("applicationId", invalid),
                      version))
          .isInstanceOf(IllegalArgumentException.class);
    }
    assertThatThrownBy(
            () ->
                defaults.updateMethod(
                    "UNKNOWN", java.util.Set.of(), null, java.util.Map.of(), version))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(
            () ->
                defaults.updateMethod(
                    "ZIMSWITCH",
                    java.util.Set.of(),
                    null,
                    java.util.Map.of("key", "value"),
                    version))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void unsolicitedCallbackCannotConfirmAnApplicationPayment() throws Exception {
    mvc.perform(
            post("/api/finance/application-payment-returns/ecocash/notify")
                .contentType("application/json")
                .content("{\"transactionOperationStatus\":\"Charged\",\"responseCode\":\"00\"}"))
        .andExpect(status().isNoContent());
    mvc.perform(
            post("/api/finance/application-payment-returns/ecocash/notify")
                .contentType("application/json")
                .content("{\"clientCorrelator\":\"fake\"}"))
        .andExpect(status().isNoContent());
    verifyNoInteractions(provider);
  }

  @Test
  void notificationOnlyTriggersAuthenticatedEnquiryForKnownUnsettledCorrelator() throws Exception {
    fee("USD");
    when(provider.initiate(any(), anyString())).thenReturn(EcoCashOnlinePayments.Result.pending());
    mvc.perform(
            post("/api/finance/application-payment-references/by-application/"
                    + application
                    + "/ecocash")
                .with(
                    jwt()
                        .jwt(
                            token ->
                                token.subject(user.toString()).claim("name", "Test Applicant")))
                .contentType("application/json")
                .content(
                    "{\"requestId\":\""
                        + UUID.randomUUID()
                        + "\",\"mobileNumber\":\"0771234567\"}"))
        .andExpect(status().isOk());
    var sent =
        org.mockito.ArgumentCaptor.forClass(
            zw.ac.uz.emhare.finance.payment.domain.model.EcoCashAttempt.class);
    verify(provider).initiate(sent.capture(), eq("Test Applicant"));
    when(provider.lookup(any()))
        .thenReturn(
            EcoCashOnlinePayments.Result.pending(),
            new EcoCashOnlinePayments.Result("CONFIRMED", "ECO-" + application));
    for (String expected : java.util.List.of("PENDING", "CONFIRMED", "CONFIRMED")) {
      mvc.perform(
              post("/api/finance/application-payment-returns/ecocash/notify")
                  .contentType("application/json")
                  .content(
                      "{\"clientCorrelator\":\""
                          + sent.getValue().correlator()
                          + "\",\"transactionOperationStatus\":\"Charged\",\"responseCode\":\"00\"}"))
          .andExpect(status().isNoContent());
      assertThat(mobile.status(application, user).state()).isEqualTo(expected);
    }
    verify(provider, times(2)).lookup(any());
  }

  @Test
  void testProfileUsesOnlyThePreproductionProviderAndTestCallback() {
    var configuration = defaults.mobileSettings();
    assertThat(configuration.baseUrl().toString())
        .isEqualTo("https://payonline.econet.co.zw/ecocashGateway-preprod/payment/v1");
    assertThat(configuration.notifyUrl().toString())
        .isEqualTo(
            "https://events.uz.ac.zw/mhare/api/finance/application-payment-returns/ecocash/notify");
    assertThat(configuration.currencies()).containsExactlyInAnyOrder("ZWG", "USD");
    assertThat(configuration.configured()).isTrue();
  }

  @org.junit.jupiter.params.ParameterizedTest
  @org.junit.jupiter.params.provider.NullAndEmptySource
  void missingDisplayNameDoesNotDiscloseTheUserIdentifier(String displayName) throws Exception {
    fee("USD");
    when(provider.initiate(any(), anyString())).thenReturn(EcoCashOnlinePayments.Result.pending());
    mvc.perform(
            post("/api/finance/application-payment-references/by-application/"
                    + application
                    + "/ecocash")
                .with(
                    jwt()
                        .jwt(
                            token -> {
                              token.subject(user.toString());
                              if (displayName != null) token.claim("name", displayName);
                            }))
                .contentType("application/json")
                .content(
                    "{\"requestId\":\""
                        + UUID.randomUUID()
                        + "\",\"mobileNumber\":\"0771234567\"}"))
        .andExpect(status().isOk());
    verify(provider).initiate(any(), eq("Applicant"));
  }

  @Test
  @org.springframework.transaction.annotation.Transactional
  void savesApprovedConnectionsAndNeverReturnsMerchantSecrets() throws Exception {
    String path = "/api/finance/defaults/payment-methods/";
    var manager = jwt().authorities(() -> "PERM_FINANCE_PAYMENT_DEFAULTS_MANAGE");
    var portal = "https://events.uz.ac.zw/mhare/api/finance/application-payment-returns/";
    String card =
        """
{"version":%d,"currencies":["ZWG"],"credentials":{"applicationId":"%s","sharedSecret":"masked-value"},
"connection":{"enabled":"true","gatewayUrl":"https://portal.host.iveri.com/Lite/Authorise.aspx",
"successfulUrl":"%ssuccessful","failUrl":"%sfailed","tryLaterUrl":"%stry-later","errorUrl":"%serror"}}
"""
            .formatted(
                defaults.current().version(), UUID.randomUUID(), portal, portal, portal, portal);
    for (String bad :
        java.util.List.of(
            card.replace("portal.host.iveri.com", "untrusted.example"),
            card.replace("events.uz.ac.zw", "other.example"),
            card.replace("true", "maybe"),
            card.replace("enabled", "unknown"),
            card.replace("\"ZWG\"", "\"ZWG\",\"EUR\""))) {
      mvc.perform(put(path + "IVERI").with(manager).contentType("application/json").content(bad))
          .andExpect(status().isBadRequest());
    }
    var result =
        mvc.perform(put(path + "IVERI").with(manager).contentType("application/json").content(card))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.methods.IVERI.connection.enabled").value("true"))
            .andReturn();
    assertThat(result.getResponse().getContentAsString()).doesNotContain("masked-value");
    assertThat(defaults.cardSettings().transactionCurrencyCode()).isEqualTo("ZWG");
    assertThat(defaults.cardSettings().ready()).isTrue();
    assertThat(defaults.current().active()).doesNotContain("IVERI");
    String wallet =
        """
{"version":%d,"currencies":["USD","ZWG"],"credentials":{},
 "connection":{"enabled":"true","baseUrl":"https://payonline.econet.co.zw/ecocashGateway-preprod/payment/v1","notifyUrl":"%secocash/notify"}}
"""
            .formatted(defaults.current().version(), portal);
    mvc.perform(
            put(path + "ECOCASH")
                .with(manager)
                .contentType("application/json")
                .content(wallet.replace("payonline.econet.co.zw", "example.test")))
        .andExpect(status().isBadRequest());
    mvc.perform(put(path + "ECOCASH").with(manager).contentType("application/json").content(wallet))
        .andExpect(status().isOk())
        .andExpect(
            jsonPath("$.methods.ECOCASH.connection.notifyUrl").value(portal + "ecocash/notify"));
    String checkout =
        """
{"version":%d,"currencies":["USD","ZWG"],"credentials":{"accessToken":"opaque-demo","entityId":"merchant-demo"},
 "connection":{"enabled":"true","gatewayUrl":"https://eu-test.oppwa.com","brands":"TESTBRAND","testMode":"EXTERNAL"}}
"""
            .formatted(defaults.current().version());
    for (String bad :
        java.util.List.of(
            checkout.replace("eu-test", "eu-prod"),
            checkout.replace("TESTBRAND", "<script>"),
            checkout.replace("EXTERNAL", "unknown"),
            checkout.replace("accessToken", "invalid"))) {
      mvc.perform(
              put(path + "ZIMSWITCH").with(manager).contentType("application/json").content(bad))
          .andExpect(status().isBadRequest());
    }
    var configured =
        mvc.perform(
                put(path + "ZIMSWITCH")
                    .with(manager)
                    .contentType("application/json")
                    .content(checkout))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.methods.ZIMSWITCH.connection.brands").value("TESTBRAND"))
            .andReturn();
    assertThat(configured.getResponse().getContentAsString())
        .doesNotContain("opaque-demo", "merchant-demo");
    assertThat(defaults.current().available()).doesNotContain("ZIMSWITCH", "IVERI");
    for (String code : java.util.List.of("ZIMSWITCH", "IVERI", "ECOCASH"))
      defaults.testConnection(code, defaults.current().version());
    assertThat(defaults.current().available()).contains("ZIMSWITCH", "IVERI", "ECOCASH");
    assertThat(defaults.current().active()).doesNotContain("ZIMSWITCH");
    defaults.update(java.util.Set.of("ZIMSWITCH", "IVERI"), defaults.current().version());
    assertThat(defaults.current().active()).containsExactlyInAnyOrder("ZIMSWITCH", "IVERI");
    assertThat(defaults.cardAvailable("ZWG")).isTrue();
    assertThat(defaults.cardAvailable("USD")).isFalse();
    var both = java.util.Set.of("USD", "ZWG");
    var updated =
        defaults.updateMethod(
            "IVERI", both, null, java.util.Map.of(), defaults.current().version());
    assertThat(updated.methods().get("IVERI").currencies()).isEqualTo(both);
    assertThat(updated.configured()).contains("IVERI");
    assertThat(updated.available()).doesNotContain("IVERI");
    var retested = defaults.testConnection("IVERI", updated.version());
    assertThat(retested.available()).contains("IVERI");
    assertThat(retested.active()).doesNotContain("IVERI");
    defaults.update(java.util.Set.of("IVERI"), retested.version());
    assertThat(defaults.cardAvailable("USD")).isTrue();
    assertThat(defaults.cardAvailable("ZWG")).isTrue();
    assertThat(defaults.cardAvailable("EUR")).isFalse();
    assertThat(defaults.activeMethods().getFirst().currencies()).isEqualTo(both);
  }

  @MockitoBean ZimSwitchClient switchClient;

  @Test
  @org.springframework.transaction.annotation.Transactional
  void bindsBrowserReturnsToTheOwnedCheckoutAndRechecksAmountBeforeCrediting() throws Exception {
    fee("USD");
    String path =
        "/api/finance/application-payment-references/by-application/" + application + "/zimswitch";
    var owner = jwt().jwt(token -> token.subject(user.toString()));
    var other = jwt().jwt(token -> token.subject(UUID.randomUUID().toString()));
    mvc.perform(post(path).with(owner)).andExpect(status().is4xxClientError());
    mvc.perform(post(path).with(other)).andExpect(status().is4xxClientError());
    var logo = UUID.randomUUID();
    defaults.updateMethod(
        "ZIMSWITCH",
        java.util.Set.of("USD"),
        logo,
        java.util.Map.of("entityId", "fixture", "accessToken", "token"),
        java.util.Map.of("enabled", "true", "brands", "LOCAL"),
        defaults.current().version());
    defaults.testConnection("ZIMSWITCH", defaults.current().version());
    defaults.update(java.util.Set.of("ZIMSWITCH"), defaults.current().version());
    assertThat(defaults.switchAvailable("ZWG")).isFalse();
    assertThat(defaults.logos(false, false, true)).containsEntry("ZIMSWITCH", logo);
    assertThat(defaults.switchSettings().toString()).doesNotContain("token");
    mvc.perform(get(path.replace("zimswitch", "payment-options")).with(owner))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.zimSwitch").value(true));
    when(switchClient.prepare(any(), any(), any(), any()))
        .thenReturn(new ZimSwitchClient.Checkout("check-ID", "sha384-" + "A".repeat(64)));
    mvc.perform(post(path).with(owner))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.checkoutId").value("check-ID"))
        .andExpect(jsonPath("$.brands").value("LOCAL"));
    mvc.perform(post(path + "/check").param("id", "unknown").with(owner))
        .andExpect(status().is4xxClientError());
    mvc.perform(post(path + "/check").param("id", "check-ID").with(other))
        .andExpect(status().is4xxClientError());
    var reference = org.mockito.ArgumentCaptor.forClass(String.class);
    verify(switchClient).prepare(any(), reference.capture(), any(), eq("USD"));
    when(switchClient.verify(any(), any(), any(), any(), any())).thenReturn(null, "payment-test");
    for (boolean paid : new boolean[] {false, true, true})
      mvc.perform(post(path + "/check").param("id", "check-ID").with(owner))
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.confirmed").value(paid));
    verify(switchClient, times(2))
        .verify(
            any(),
            eq("check-ID"),
            eq(reference.getValue()),
            eq(new BigDecimal("20.00")),
            eq("USD"));
    assertThat(finance.findApplicantPaymentReference(application, user).workflowCleared()).isTrue();
    mvc.perform(post(path).with(owner)).andExpect(status().is4xxClientError());
  }

  @Test
  @org.springframework.transaction.annotation.Transactional
  void disconnectingAMethodStopsNewCheckoutsAndDoesNotLeakASavedToken() {
    var empty = java.util.Map.<String, String>of();
    var usd = java.util.Set.of("USD");
    var c =
        defaults.updateMethod(
            "ZIMSWITCH",
            java.util.Set.of(),
            null,
            java.util.Map.of("accessToken", "fake", "entityId", "sample"),
            java.util.Map.of("enabled", "true", "brands", "TEST"),
            defaults.current().version());
    assertThat(c.available()).doesNotContain("ZIMSWITCH");
    assertThat(defaults.logos(false, false, true)).isEmpty();
    c = defaults.updateMethod("ZIMSWITCH", usd, null, empty, c.version());
    c = defaults.testConnection("ZIMSWITCH", c.version());
    c = defaults.update(java.util.Set.of("ZIMSWITCH"), c.version());
    assertThat(defaults.switchAvailable("USD")).isTrue();
    c =
        defaults.updateMethod(
            "ZIMSWITCH", usd, null, empty, java.util.Map.of("enabled", "false"), c.version());
    assertThat(c.active()).isEmpty();
    assertThat(c.methods().get("ZIMSWITCH").configuredKeys())
        .containsExactlyInAnyOrder("entityId", "accessToken");
    c =
        defaults.updateMethod(
            "IVERI",
            java.util.Set.of(),
            null,
            empty,
            java.util.Map.of("enabled", "false"),
            c.version());
    assertThat(c.available()).doesNotContain("IVERI");
    c = defaults.update(java.util.Set.of("ECOCASH"), c.version());
    c = defaults.updateMethod("ECOCASH", java.util.Set.of(), null, empty, c.version());
    assertThat(c.active()).isEmpty();
  }
}
