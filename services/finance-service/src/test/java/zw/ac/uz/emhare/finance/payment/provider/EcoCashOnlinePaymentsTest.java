package zw.ac.uz.emhare.finance.payment.provider;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

import java.math.BigDecimal;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import zw.ac.uz.emhare.finance.payment.domain.model.EcoCashAttempt;

class EcoCashOnlinePaymentsTest {
  final EcoCashSettings settings =
      new EcoCashSettings(
          true,
          java.net.URI.create("https://test.invalid/payment/v1"),
          java.net.URI.create(
              "https://notify.invalid/api/finance/application-payment-returns/ecocash/notify"),
          "user",
          "pass",
          "code",
          "secret",
          "merchant-number",
          "terminal",
          "Harare",
          "Super",
          "Merchant",
          Set.of("USD"));
  final RestClient.Builder builder = RestClient.builder();
  final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
  final EcoCashOnlinePayments client = new EcoCashOnlinePayments(settings, builder);
  final EcoCashAttempt attempt =
      new EcoCashAttempt(
          UUID.randomUUID(),
          UUID.randomUUID(),
          "FEE-22",
          new BigDecimal("20.00"),
          "USD",
          "771234567");

  String response(String state, String code) {
    return """
{"clientCorrelator":"%s","referenceCode":"FEE-22","endUserId":"771234567","ecocashReference":"PROVIDER-123","transactionOperationStatus":"%s","responseCode":"%s"}
"""
        .formatted(attempt.correlator(), state, code);
  }

  @org.junit.jupiter.params.ParameterizedTest
  @org.junit.jupiter.params.provider.ValueSource(strings = {"ecocash-uat", "production"})
  void exposesRejectionHtmlAndSupportIdOnlyForTestEnquiries(String profile) {
    var logger =
        (ch.qos.logback.classic.Logger)
            org.slf4j.LoggerFactory.getLogger(EcoCashOnlinePayments.class);
    var events =
        new ch.qos.logback.core.read.ListAppender<ch.qos.logback.classic.spi.ILoggingEvent>();
    var id = UUID.randomUUID();
    org.springframework.test.util.ReflectionTestUtils.setField(attempt, "id", id);
    String html =
        "<html><head><title>Request Rejected</title></head><body>The requested URL was rejected. Please consult with your administrator.<br><br>Your support ID is: 01234567890123456789<br><br><a href='javascript:history.back();'>[Go Back]</a></body></html>";
    String reflected =
        "<html><body>Access Denied\r\n<script>private-value</script><input value='secret'>263771234567 "
            + attempt.correlator()
            + " Support ID: 9876543210123456789</body></html>private-value";
    events.start();
    logger.addAppender(events);
    try (var context =
        new org.springframework.context.annotation.AnnotationConfigApplicationContext()) {
      context.getEnvironment().setActiveProfiles(profile);
      context.registerBean(EcoCashOnlinePayments.class, () -> client);
      context.refresh();
      for (String reply :
          java.util.List.of(
              html, html, reflected, "<html>Sign in</html>", "<html>Request blocked</html>")) {
        server.expect(anything()).andRespond(withSuccess(reply, MediaType.TEXT_HTML));
      }
      assertThat(client.initiate(attempt, "Example Applicant").state()).isEqualTo("PENDING");
      for (int i = 0; i < 4; i++) assertThat(client.lookup(attempt).state()).isEqualTo("PENDING");
      server.verify();
      var messages =
          events.list.stream()
              .map(ch.qos.logback.classic.spi.ILoggingEvent::getFormattedMessage)
              .toList();
      assertThat(messages)
          .allSatisfy(
              message ->
                  assertThat(message)
                      .doesNotContain(
                          "private-value",
                          "secret",
                          "771234567",
                          attempt.correlator(),
                          "<script>",
                          "\r",
                          "\n",
                          "Sign in"));
      var pages = messages.stream().filter(message -> message.contains("rejectionHtml=")).toList();
      if (profile.equals("ecocash-uat")) {
        assertThat(pages).hasSize(3);
        assertThat(pages.get(0))
            .contains("attemptId=" + id, "supportId=01234567890123456789", "rejectionHtml=" + html);
        assertThat(pages.get(1))
            .contains("supportId=9876543210123456789", "Access Denied", "[redacted]");
        assertThat(pages.get(2)).contains("supportId=unknown", "<html>Request blocked</html>");
      } else {
        assertThat(pages).isEmpty();
        assertThat(messages)
            .allSatisfy(
                message -> assertThat(message).doesNotContain("<html>", "01234567890123456789"));
      }
    } finally {
      logger.detachAppender(events);
      events.stop();
    }
  }

  @Test
  void preproductionEnquiryUsesBasicGetWithoutCookieOrChargeBodyAndLogsPausedStatus() {
    var uat =
        merchant(
            true, java.net.URI.create(PaymentConnections.CASH_TEST), "user", "pass", Set.of("USD"));
    var logger =
        (ch.qos.logback.classic.Logger)
            org.slf4j.LoggerFactory.getLogger(EcoCashOnlinePayments.class);
    var events =
        new ch.qos.logback.core.read.ListAppender<ch.qos.logback.classic.spi.ILoggingEvent>();
    events.start();
    logger.addAppender(events);
    try {
      server
          .expect(
              requestTo(
                  PaymentConnections.CASH_TEST
                      + "/263771234567/transactions/amount/"
                      + attempt.correlator()))
          .andExpect(method(HttpMethod.GET))
          .andExpect(header("Authorization", "Basic dXNlcjpwYXNz"))
          .andExpect(headerDoesNotExist("Cookie"))
          .andExpect(content().contentType(MediaType.APPLICATION_FORM_URLENCODED))
          .andExpect(content().string(""))
          .andRespond(
              withSuccess(
                  response("PENDING SUBSCRIBER VALIDATION", "PAUSED")
                      .replace("{", "{\"merchantPin\":\"private-value\",")
                      .replace("\"PROVIDER-123\"", "null"),
                  MediaType.APPLICATION_JSON));
      var result = new EcoCashOnlinePayments(uat, builder).lookup(attempt);
      assertThat(result.state()).isEqualTo("PENDING");
      assertThat(events.list)
          .singleElement()
          .satisfies(
              event ->
                  assertThat(event.getFormattedMessage())
                      .contains(
                          "providerStatus=PENDING SUBSCRIBER VALIDATION", "responseCode=PAUSED")
                      .doesNotContain("private-value", "771234567", attempt.correlator()));
      server.verify();
    } finally {
      logger.detachAppender(events);
      events.stop();
    }
  }

  @Test
  void logsOnlySafeResponseEvidenceForEachChargeAndEnquiry() {
    var logger =
        (ch.qos.logback.classic.Logger)
            org.slf4j.LoggerFactory.getLogger(EcoCashOnlinePayments.class);
    var events =
        new ch.qos.logback.core.read.ListAppender<ch.qos.logback.classic.spi.ILoggingEvent>();
    events.start();
    logger.addAppender(events);
    var attemptId = UUID.randomUUID();
    org.springframework.test.util.ReflectionTestUtils.setField(attempt, "id", attemptId);
    try {
      server
          .expect(anything())
          .andRespond(withSuccess(response("Pending", "01"), MediaType.APPLICATION_JSON));
      server
          .expect(anything())
          .andRespond(
              withSuccess("<html>Request Rejected. private-value</html>", MediaType.TEXT_HTML));
      server
          .expect(anything())
          .andRespond(withSuccess("<html>private-value</html>", MediaType.TEXT_HTML));
      server.expect(anything()).andRespond(withSuccess("private-value", MediaType.TEXT_PLAIN));
      server
          .expect(anything())
          .andRespond(withSuccess("{private-value", MediaType.APPLICATION_JSON));
      server.expect(anything()).andRespond(withSuccess());
      server
          .expect(anything())
          .andRespond(
              withStatus(org.springframework.http.HttpStatus.UNAUTHORIZED).body("private-value"));
      server
          .expect(anything())
          .andRespond(withException(new java.net.SocketTimeoutException("private-value")));
      server.expect(anything()).andRespond(withException(new java.io.IOException("private-value")));
      server
          .expect(anything())
          .andRespond(
              withSuccess(response("private-value", "private-value"), MediaType.APPLICATION_JSON));
      server
          .expect(anything())
          .andRespond(withSuccess(response("Charged", "00"), MediaType.APPLICATION_JSON));
      assertThat(client.initiate(attempt, "Example Applicant").state()).isEqualTo("PENDING");
      for (int i = 0; i < 9; i++) assertThat(client.lookup(attempt).state()).isEqualTo("PENDING");
      assertThat(client.lookup(attempt).state()).isEqualTo("CONFIRMED");
      server.verify();
      var messages =
          events.list.stream()
              .map(ch.qos.logback.classic.spi.ILoggingEvent::getFormattedMessage)
              .toList();
      assertThat(messages)
          .hasSize(11)
          .allSatisfy(
              message ->
                  assertThat(message)
                      .contains("EcoCash", "attemptId=" + attemptId)
                      .doesNotContain(
                          "private-value",
                          "Example Applicant",
                          "771234567",
                          "PROVIDER-123",
                          "secret",
                          "merchant-number",
                          "Authorization",
                          "FEE-22",
                          attempt.correlator()));
      assertThat(messages.get(0))
          .contains(
              "operation=charge", "httpStatus=200", "providerStatus=Pending", "responseCode=01");
      assertThat(messages.get(1)).contains("operation=enquiry", "httpStatus=200", "HTML_REJECTED");
      assertThat(messages.get(2)).contains("HTML");
      assertThat(messages.get(3)).contains("UNSUPPORTED_CONTENT");
      assertThat(messages.get(4)).contains("httpStatus=200", "UNREADABLE");
      assertThat(messages.get(5)).contains("EMPTY");
      assertThat(messages.get(6)).contains("httpStatus=401", "HTTP_ERROR");
      assertThat(messages.get(7)).contains("TIMEOUT");
      assertThat(messages.get(8)).contains("REQUEST_FAILED");
      assertThat(messages.get(9)).contains("providerStatus=unknown", "responseCode=unknown");
      assertThat(messages.get(10))
          .contains("providerStatus=Charged", "responseCode=00", "result=CONFIRMED");
    } finally {
      logger.detachAppender(events);
      events.stop();
    }
  }

  @Test
  void initiationUsesMerchantContractAndLookupUsesTheOriginalAttempt() {
    server
        .expect(requestTo("https://test.invalid/payment/v1/transactions/amount"))
        .andExpect(method(HttpMethod.POST))
        .andExpect(
            request ->
                assertThat(request.getHeaders().getFirst("Authorization")).startsWith("Basic "))
        .andExpect(jsonPath("$.clientCorrelator").value(attempt.correlator()))
        .andExpect(jsonPath("$.endUserId").value("263771234567"))
        .andExpect(
            jsonPath("$.notifyUrl")
                .value(
                    "https://notify.invalid/api/finance/application-payment-returns/ecocash/notify"))
        .andExpect(jsonPath("$.transactionOperationStatus").value("Charged"))
        .andExpect(jsonPath("$.currencyCode").value("USD"))
        .andExpect(jsonPath("$.remarks").value("Merchant"))
        .andExpect(jsonPath("$.paymentAmount.chargeMetaData.onBeHalfOf").value("Example Applicant"))
        .andExpect(jsonPath("$.referenceCode").value("FEE-22"))
        .andExpect(jsonPath("$.paymentAmount.charginginformation.amount").value(20))
        .andExpect(jsonPath("$.paymentAmount.charginginformation.currency").value("USD"))
        .andExpect(jsonPath("$.merchantPin").value("secret"))
        .andRespond(withSuccess(response("Pending", "01"), MediaType.APPLICATION_JSON));
    server
        .expect(
            requestTo(
                "https://test.invalid/payment/v1/263771234567/transactions/amount/"
                    + attempt.correlator()))
        .andExpect(method(HttpMethod.POST))
        .andRespond(withSuccess(response("Charged", "00"), MediaType.APPLICATION_JSON));
    assertThat(client.initiate(attempt, "Example Applicant").state()).isEqualTo("PENDING");
    assertThat(client.lookup(attempt).providerReference()).isEqualTo("PROVIDER-123");
    server.verify();
  }

  @Test
  void failedWalletTransactionRequiresMatchingEvidenceAndBothFailureFields() {
    String failed =
        response("FAILED", "FAILED")
            .replace(
                "{",
                "{\"paymentAmount\":{\"charginginformation\":{\"amount\":20,\"currency\":\"USD\"}},");
    for (String body :
        new String[] {
          failed,
          failed.replace("FEE-22", "another"),
          failed.replace("20,", "21,"),
          failed.replace("PROVIDER-123", ""),
          response("FAILED", "PAUSED"),
          response("PENDING SUBSCRIBER VALIDATION", "FAILED")
        }) server.expect(anything()).andRespond(withSuccess(body, MediaType.APPLICATION_JSON));

    assertThat(client.lookup(attempt))
        .isEqualTo(new EcoCashOnlinePayments.Result("FAILED", "PROVIDER-123"));
    for (int index = 0; index < 3; index++)
      assertThat(client.lookup(attempt)).isEqualTo(EcoCashOnlinePayments.Result.hold());
    assertThat(client.lookup(attempt)).isEqualTo(EcoCashOnlinePayments.Result.pending());
    assertThat(client.lookup(attempt)).isEqualTo(EcoCashOnlinePayments.Result.pending());
    server.verify();
  }

  @Test
  void onlyPreproductionGetAcceptsCorrelatorAsReferenceWithFullMatchingChargeDetails() {
    var uat =
        new EcoCashOnlinePayments(
            merchant(
                true,
                java.net.URI.create(PaymentConnections.CASH_TEST),
                "user",
                "pass",
                Set.of("USD")),
            builder);
    String paused =
        response("PENDING SUBSCRIBER VALIDATION", "PAUSED")
            .replace("FEE-22", attempt.correlator())
            .replace("\"PROVIDER-123\"", "null");
    String details =
        "\"currencyCode\":\"USD\",\"paymentAmount\":{\"charginginformation\":{\"amount\":20.0,\"currency\":\"USD\"}},";
    String matching = paused.replace("{", "{" + details);
    String failed =
        response("FAILED", "FAILED")
            .replace("FEE-22", attempt.correlator())
            .replace("{", "{" + details);
    for (String body :
        new String[] {
          matching,
          failed,
          paused,
          matching.replace("20.0", "10.0"),
          matching.replace("USD", "ZWG"),
          matching.replace("771234567", "771111111"),
          matching.replace("referenceCode\":\"", "referenceCode\":\"x"),
          matching,
          matching,
          matching.replace("PAUSED", "01"),
          matching.replace("null", "\"unexpected\"")
        }) server.expect(anything()).andRespond(withSuccess(body, MediaType.APPLICATION_JSON));
    assertThat(uat.lookup(attempt).state()).isEqualTo("PENDING");
    assertThat(uat.lookup(attempt))
        .isEqualTo(new EcoCashOnlinePayments.Result("FAILED", "PROVIDER-123"));
    for (int i = 0; i < 5; i++)
      assertThat(uat.lookup(attempt)).isEqualTo(EcoCashOnlinePayments.Result.hold());
    assertThat(client.lookup(attempt)).isEqualTo(EcoCashOnlinePayments.Result.hold());
    assertThat(uat.initiate(attempt, "Applicant")).isEqualTo(EcoCashOnlinePayments.Result.hold());
    assertThat(uat.lookup(attempt)).isEqualTo(EcoCashOnlinePayments.Result.pending());
    assertThat(uat.lookup(attempt)).isEqualTo(EcoCashOnlinePayments.Result.pending());
    server.verify();
  }

  @Test
  void ambiguousResponseIsNeverPaidOrRetried() {
    server.expect(anything()).andRespond(withServerError());
    assertThat(client.initiate(attempt, "Example Applicant").state()).isEqualTo("PENDING");
    server.verify();
  }

  @Test
  void mismatchedEvidenceIsHeldForFinance() {
    for (String mismatch :
        new String[] {
          response("Charged", "00").replace("FEE-22", "FEE-23"),
          response("Charged", "00").replace("771234567", "771111111"),
          response("Charged", "00").replace(attempt.correlator(), "other"),
          response("Charged", "00").replace("PROVIDER-123", ""),
          response("Charged", "00")
              .replace(
                  "{",
                  "{\"paymentAmount\":{\"charginginformation\":{\"amount\":2,\"currency\":\"USD\"}},")
        }) {
      server.expect(anything()).andRespond(withSuccess(mismatch, MediaType.APPLICATION_JSON));
    }
    for (int i = 0; i < 5; i++)
      assertThat(client.lookup(attempt).state()).isEqualTo("RECONCILIATION_REQUIRED");
    server.verify();
  }

  @Test
  void businessRejectionOfChargeCanBeRetriedButMissingLookupIsInconclusive() {
    server
        .expect(anything())
        .andRespond(withStatus(org.springframework.http.HttpStatus.UNPROCESSABLE_ENTITY));
    server.expect(anything()).andRespond(withResourceNotFound());
    assertThat(client.initiate(attempt, "Example Applicant").state()).isEqualTo("FAILED");
    assertThat(client.lookup(attempt).state()).isEqualTo("PENDING");
  }

  @Test
  void enquiryFailureCannotReleaseAnAttemptForAnotherCharge() {
    server
        .expect(anything())
        .andRespond(withStatus(org.springframework.http.HttpStatus.UNPROCESSABLE_ENTITY));
    server
        .expect(anything())
        .andRespond(withException(new java.net.http.HttpTimeoutException("timeout")));
    server
        .expect(anything())
        .andRespond(
            request -> {
              throw new org.springframework.web.client.RestClientException("request failed");
            });
    server
        .expect(anything())
        .andRespond(
            withStatus(org.springframework.http.HttpStatus.FOUND)
                .contentType(MediaType.APPLICATION_JSON)
                .body(response("Charged", "00")));
    for (int i = 0; i < 4; i++) assertThat(client.lookup(attempt).state()).isEqualTo("PENDING");
    server.verify();
  }

  @Test
  void requiresEnabledMerchantAndApprovedCurrency() {
    assertThat(settings.supports("USD")).isTrue();
    assertThat(settings.supports("ZWG")).isFalse();
    assertThat(settings.toString()).doesNotContain("secret", "pass", "merchant-number");
    assertThat(EcoCashAttempt.phone(" +263 77 123 4567 ")).isEqualTo("771234567");
    assertThat(EcoCashAttempt.phone("0771234567")).isEqualTo("771234567");
    assertThatThrownBy(() -> EcoCashAttempt.phone("12345"))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @org.junit.jupiter.params.ParameterizedTest
  @org.junit.jupiter.params.provider.NullSource
  @org.junit.jupiter.params.provider.ValueSource(
      strings = {
        "http://ecocash.invalid",
        "https:/missing-host",
        "https://user@ecocash.invalid",
        "https://ecocash.invalid/pay?q=1",
        "https://ecocash.invalid/pay#fragment"
      })
  void invalidMerchantEndpointsCannotInitiateOrQuery(String endpoint) {
    var merchant =
        merchant(
            true,
            endpoint == null ? null : java.net.URI.create(endpoint),
            "user",
            "secret",
            Set.of("USD"));
    assertThat(merchant.configured()).isFalse();
    var disabled = new EcoCashOnlinePayments(merchant, builder);
    assertThatThrownBy(() -> disabled.initiate(attempt, "Example Applicant"))
        .isInstanceOf(IllegalStateException.class);
    assertThat(disabled.lookup(attempt).state()).isEqualTo("PENDING");
    server.verify();
  }

  @Test
  void disablingTheContractOrOmittingCurrencyOrCredentialsKeepsItUnavailable() {
    assertThat(merchant(false, settings.baseUrl(), "user", "secret", Set.of("USD")).supports("USD"))
        .isFalse();
    assertThat(merchant(true, settings.baseUrl(), "user", "secret", null).supports("USD"))
        .isFalse();
    assertThat(merchant(true, settings.baseUrl(), null, "secret", Set.of("USD")).configured())
        .isFalse();
    assertThat(merchant(true, settings.baseUrl(), "user", " ", Set.of("USD")).configured())
        .isFalse();
  }

  private EcoCashSettings merchant(
      boolean enabled, java.net.URI url, String user, String password, Set<String> currencies) {
    return new EcoCashSettings(
        enabled,
        url,
        settings.notifyUrl(),
        user,
        password,
        settings.merchantCode(),
        settings.merchantPin(),
        settings.merchantNumber(),
        settings.terminalId(),
        settings.location(),
        settings.superMerchantName(),
        settings.merchantName(),
        currencies);
  }

  @org.junit.jupiter.params.ParameterizedTest
  @org.junit.jupiter.params.provider.ValueSource(
      strings = {
        "{}",
        "{\"charginginformation\":{\"currency\":\"USD\"}}",
        "{\"charginginformation\":{\"amount\":20,\"currency\":\"ZWG\"}}"
      })
  void returnedChargeDetailsMustMatchEveryQuotedField(String payment) {
    var payload = response("Charged", "00").trim();
    payload = payload.substring(0, payload.length() - 1) + ",\"paymentAmount\":" + payment + "}";
    server.expect(anything()).andRespond(withSuccess(payload, MediaType.APPLICATION_JSON));
    assertThat(client.lookup(attempt).state()).isEqualTo("RECONCILIATION_REQUIRED");
  }

  @Test
  void onlyConfirmedStatusAndSuccessfulResponseWithBoundedReferenceArePosted() {
    for (String reply :
        new String[] {
          response("Charged", "01"),
          response("Charged", "00").replace("\"PROVIDER-123\"", "null"),
          response("Charged", "00").replace("PROVIDER-123", "x".repeat(121)),
          response("Charged", "00")
              .replace(
                  "{",
                  "{\"paymentAmount\":{\"charginginformation\":{\"amount\":20,\"currency\":\"USD\"}},")
        }) server.expect(anything()).andRespond(withSuccess(reply, MediaType.APPLICATION_JSON));
    server.expect(anything()).andRespond(withSuccess());
    server
        .expect(anything())
        .andRespond(
            request -> {
              throw new java.io.IOException("Disconnected before the reply");
            });
    assertThat(client.lookup(attempt).state()).isEqualTo("PENDING");
    assertThat(client.lookup(attempt).state()).isEqualTo("RECONCILIATION_REQUIRED");
    assertThat(client.lookup(attempt).state()).isEqualTo("RECONCILIATION_REQUIRED");
    assertThat(client.lookup(attempt).state()).isEqualTo("CONFIRMED");
    assertThat(client.lookup(attempt).state()).isEqualTo("PENDING");
    assertThat(client.initiate(attempt, "Example Applicant").state()).isEqualTo("PENDING");
    server.verify();
  }

  @org.junit.jupiter.params.ParameterizedTest
  @org.junit.jupiter.params.provider.ValueSource(strings = {"ZiG", "932"})
  void localChargesMapToZigWithoutConvertingTheTransactionAmount(String currency) {
    var zig =
        new EcoCashAttempt(
            UUID.randomUUID(),
            UUID.randomUUID(),
            "A2700001/1",
            new BigDecimal("182.34"),
            "ZWG",
            "0771234567");
    var gateway =
        new EcoCashOnlinePayments(
            merchant(true, settings.baseUrl(), "user", "pass", Set.of("ZWG")), builder);
    server
        .expect(requestTo("https://test.invalid/payment/v1/transactions/amount"))
        .andExpect(jsonPath("$.referenceCode").value("A2700001/1"))
        .andExpect(jsonPath("$.currencyCode").value("ZiG"))
        .andExpect(jsonPath("$.paymentAmount.charginginformation.currency").value("ZiG"))
        .andExpect(jsonPath("$.paymentAmount.charginginformation.amount").value(182.34))
        .andRespond(
            withSuccess(
                response("Charged", "00")
                    .replace("FEE-22", zig.referenceCode())
                    .replace(attempt.correlator(), zig.correlator())
                    .replace("771234567", "263771234567")
                    .replace(
                        "{",
                        "{\"paymentAmount\":{\"charginginformation\":{\"amount\":182.34,\"currency\":\""
                            + currency
                            + "\"}},"),
                MediaType.APPLICATION_JSON));
    assertThat(gateway.initiate(zig, "Example Applicant").state()).isEqualTo("CONFIRMED");
    assertThat(zig.currency()).isEqualTo("ZWG");
    server.verify();
  }

  @org.junit.jupiter.params.ParameterizedTest
  @org.junit.jupiter.params.provider.CsvSource({
    "840,CONFIRMED",
    "932,RECONCILIATION_REQUIRED",
    "ZiG,RECONCILIATION_REQUIRED"
  })
  void explicitProviderCurrencyMustMatchEvenWithoutChargeDetails(String currency, String state) {
    server
        .expect(anything())
        .andRespond(
            withSuccess(
                response("Charged", "00").replace("{", "{\"currencyCode\":\"" + currency + "\","),
                MediaType.APPLICATION_JSON));
    assertThat(client.lookup(attempt).state()).isEqualTo(state);
  }

  @Test
  void unsupportedLocalAndUnrelatedWalletCodesAreUnavailable() {
    assertThat(
            merchant(true, settings.baseUrl(), "user", "pass", Set.of("ZWL", "EUR"))
                .supports("ZWL"))
        .isFalse();
    assertThat(
            merchant(true, settings.baseUrl(), "user", "pass", Set.of("ZWL", "EUR"))
                .supports("EUR"))
        .isFalse();
  }

  @org.junit.jupiter.params.ParameterizedTest
  @org.junit.jupiter.params.provider.CsvSource({
    "ZWG,ZWG,CONFIRMED",
    "ZWG,USD,RECONCILIATION_REQUIRED",
    "EUR,USD,RECONCILIATION_REQUIRED"
  })
  void enquiriesDoNotApplyOtherCurrenciesToLocalPayments(
      String expected, String actual, String state) {
    var local =
        new EcoCashAttempt(
            UUID.randomUUID(),
            UUID.randomUUID(),
            "FEE-22",
            new BigDecimal("20.00"),
            expected,
            "0771234567");
    var payload =
        response("Charged", "00")
            .replace(attempt.correlator(), local.correlator())
            .replace("{", "{\"currencyCode\":\"" + actual + "\",");
    server.expect(anything()).andRespond(withSuccess(payload, MediaType.APPLICATION_JSON));
    assertThat(client.lookup(local).state()).isEqualTo(state);
  }

  @Test
  void missingNotificationUrlPreventsActivation() {
    var noCallback =
        new EcoCashSettings(
            true,
            settings.baseUrl(),
            null,
            "user",
            "pass",
            "code",
            "secret",
            "merchant-number",
            "terminal",
            "Harare",
            "Super",
            "Merchant",
            Set.of("USD"));
    assertThat(noCallback.configured()).isFalse();
  }
}
