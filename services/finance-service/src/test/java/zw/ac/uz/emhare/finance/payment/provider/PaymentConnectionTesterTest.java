package zw.ac.uz.emhare.finance.payment.provider;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

import java.net.URI;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.http.*;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/**
 * @author Tinashe K
 */
class PaymentConnectionTesterTest {
  private final RestClient.Builder builder = RestClient.builder();
  private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
  private final PaymentConnectionTester tester =
      new PaymentConnectionTester(builder.build(), () -> "testtrace");
  private final ZimSwitchSettings cards =
      new ZimSwitchSettings(Map.of("entityId", "merchant", "accessToken", "fixture"), true);

  @Test
  void switchOnlyAcceptsRecognisedLookupReplies() {
    for (var code : List.of("700.400.580", "800.100.100", "")) {
      server.reset();
      server
          .expect(
              requestTo(
                  "https://eu-test.oppwa.com/v1/query?entityId=merchant&merchantTransactionId=testtrace"))
          .andExpect(method(HttpMethod.GET))
          .andExpect(header("Authorization", "Bearer fixture"))
          .andRespond(
              withStatus(HttpStatus.NOT_FOUND)
                  .contentType(MediaType.APPLICATION_JSON)
                  .body("{\"result\":{\"code\":\"" + code + "\"}}"));
      assertThat(tester.check(cards).passed()).isEqualTo(!code.isEmpty() && code.startsWith("700"));
      server.verify();
    }
    for (var status :
        List.of(
            HttpStatus.UNAUTHORIZED,
            HttpStatus.FORBIDDEN,
            HttpStatus.BAD_GATEWAY,
            HttpStatus.TOO_MANY_REQUESTS,
            HttpStatus.FOUND,
            HttpStatus.OK)) {
      server.reset();
      server
          .expect(anything())
          .andRespond(withStatus(status).contentType(MediaType.TEXT_HTML).body("login"));
      assertThat(tester.check(cards).passed()).isFalse();
    }
  }

  @Test
  void reportsOnlySafeStatusAndProviderCodes() {
    server.expect(anything()).andRespond(withStatus(HttpStatus.FORBIDDEN).body("private token"));
    var denied = tester.check(cards);
    assertThat(denied.httpStatus()).isEqualTo(403);
    assertThat(denied.response()).contains("access");
    assertThat(denied.operation()).contains("GET /v1/query");
    assertThat(denied.toString()).doesNotContain("private token", "fixture", "testtrace");
    server.reset();
    server
        .expect(anything())
        .andRespond(
            withSuccess(
                "{\"result\":{\"code\":\"800.100.100\",\"description\":\"private token\"}}",
                MediaType.APPLICATION_JSON));
    assertThat(tester.check(cards).response())
        .contains("800.100.100")
        .doesNotContain("private token");
    server.reset();
    server
        .expect(anything())
        .andRespond(withException(new java.net.SocketTimeoutException("private token")));
    var timeout = tester.check(cards);
    assertThat(timeout.httpStatus()).isNull();
    assertThat(timeout.response()).contains("timed out").doesNotContain("private token");
    server.reset();
    server.expect(anything()).andRespond(withException(new java.io.IOException("private token")));
    assertThat(tester.check(cards).response()).contains("network");
    server.reset();
    server
        .expect(anything())
        .andRespond(withException(new javax.net.ssl.SSLException("private token")));
    assertThat(tester.check(cards).response()).contains("certificate");
    server.reset();
    server
        .expect(anything())
        .andRespond(withException(new java.net.http.HttpTimeoutException("private token")));
    assertThat(tester.check(cards).response()).contains("timed out");
    server.reset();
    server.expect(anything()).andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));
    assertThat(tester.check(cards).passed()).isFalse();
    server.reset();
    server
        .expect(anything())
        .andRespond(
            withSuccess("{\"result\":{\"code\":\"private token\"}}", MediaType.APPLICATION_JSON));
    assertThat(tester.check(cards).response()).doesNotContain("private token");
  }

  private EcoCashSettings wallet(String number) {
    return wallet(number, PaymentConnections.CASH_TEST);
  }

  private EcoCashSettings wallet(String number, String baseUrl) {
    return new EcoCashSettings(
        true,
        URI.create(baseUrl),
        URI.create("https://example.test/notify"),
        "user",
        "pass",
        "code",
        "pin",
        number,
        "id",
        "location",
        "super",
        "merchant",
        Set.of("USD"));
  }

  @Test
  void invalidSubscriberNeverSendsCredentials() {
    assertThat(new PaymentConnectionTester().check(wallet("invalid"), true).passed()).isFalse();
    assertThat(tester.check(wallet("not-a-number"), true).passed()).isFalse();
  }

  @Test
  void emptyWalletReplyProvesTestConnectivityOnly() {
    server.expect(anything()).andRespond(withSuccess());
    var result = tester.check(wallet("0771234567"), true);
    assertThat(result.passed()).isTrue();
    assertThat(result.httpStatus()).isEqualTo(200);
    assertThat(result.response()).contains("empty", "connectivity only");
  }

  @Test
  void testWalletChecksReachabilityWhenTheUnusedReferenceHasNoStandardStatus() {
    var wallet = wallet("0771234567");
    for (String body :
        List.of(
            "No record for testtrace",
            "Transaction not found for clientCorrelator=testtrace",
            "{\"responseMessage\":\"No such payment testtrace\"}",
            "{\"error\":\"Transaction not found for testtrace\"}",
            "<response>Unknown reference testtrace</response>")) {
      for (boolean testCheckout : List.of(true, false)) {
        server.reset();
        server.expect(anything()).andRespond(withSuccess(body, MediaType.TEXT_PLAIN));
        var result = tester.check(wallet, testCheckout);
        assertThat(result.passed()).as(body).isEqualTo(testCheckout);
        assertThat(result.httpStatus()).isEqualTo(200);
        assertThat(result.response()).doesNotContain("testtrace", body);
        if (testCheckout) assertThat(result.response()).contains("connectivity only");
      }
      server.reset();
      server.expect(anything()).andRespond(withStatus(HttpStatus.NOT_FOUND).body(body));
      assertThat(tester.check(wallet, true).passed()).isFalse();
    }
  }

  @Test
  void testWalletExplainsRejectedRequestsWithoutExposingTheReply() {
    var wallet = wallet("0771234567");
    for (String body :
        List.of(
            "Unauthorized: testtrace",
            "{\"error\":\"Access denied\",\"message\":\"Transaction not found\"}",
            "{\"message\":\"Invalid username or password testtrace\"}",
            "Authentication failed for testtrace",
            "<!DOCTYPE html><html>testtrace</html>")) {
      server.reset();
      server.expect(anything()).andRespond(withSuccess(body, MediaType.TEXT_PLAIN));
      var result = tester.check(wallet, true);
      assertThat(result.passed()).as(body).isFalse();
      assertThat(result.response())
          .contains(body.startsWith("<") ? "web page" : "credentials")
          .doesNotContain(body, "testtrace");
    }
  }

  @Test
  void walletAcceptsMissingReferencesAsTextOrJsonEvenWithTheWrongContentType() {
    for (String body :
        List.of("Transaction not found", "{\"message\":\"Transaction not found\"}")) {
      server.reset();
      server.expect(anything()).andRespond(withSuccess(body, MediaType.TEXT_PLAIN));
      assertThat(tester.check(wallet("0771234567"), true).passed()).isTrue();
    }
  }

  @Test
  void sandboxUsesAnAuthenticatedGetAndLocalNumber() {
    server
        .expect(
            requestTo(PaymentConnections.CASH_SANDBOX + "/771234567/transactions/amount/testtrace"))
        .andExpect(method(HttpMethod.GET))
        .andExpect(header("Authorization", "Basic dXNlcjpwYXNz"))
        .andRespond(
            withStatus(HttpStatus.NOT_FOUND)
                .contentType(MediaType.TEXT_PLAIN)
                .body("Transaction not found"));
    var result = tester.check(wallet("+263771234567", PaymentConnections.CASH_SANDBOX), true);
    assertThat(result.operation()).startsWith("GET ");
    assertThat(result.passed()).isTrue();
    server.verify();
  }

  @Test
  void walletNeverConfusesAnEmptyReplyOutsideTestOrAnExplicitErrorWithSuccess() {
    var wallet = wallet("0771234567");
    server.expect(anything()).andRespond(withSuccess("null", MediaType.APPLICATION_JSON));
    server.expect(anything()).andRespond(withStatus(HttpStatus.NOT_FOUND));
    assertThat(tester.check(wallet, false).passed()).isFalse();
    assertThat(tester.check(wallet, true).passed()).isFalse();
    for (String body :
        List.of(
            "Access denied",
            "<html>Sign in</html>",
            "{broken",
            "{\"error\":\"Invalid credentials\"}")) {
      server.reset();
      server.expect(anything()).andRespond(withSuccess(body, MediaType.TEXT_PLAIN));
      var denied = tester.check(wallet, true);
      assertThat(denied.passed()).isFalse();
      assertThat(denied.response()).doesNotContain(body, "testtrace");
    }
  }

  @Test
  void walletUsesOnlyAnAuthenticatedStatusEnquiry() {
    for (String number : List.of("0771234567", "771234567", "+263771234567")) {
      var wallet = wallet(number);
      for (String body :
          List.of(
              "{\"message\":\"Transaction not found\"}",
              "{\"message\":\"Invalid credentials\"}",
              "{}",
              "{\"transactionOperationStatus\":\"Pending\"}",
              "{\"error\":\"Access denied\"}",
              "{\"error\":\"Transaction not found\"}",
              "{\"clientCorrelator\":\"testtrace\",\"transactionOperationStatus\":\"Rejected\"}",
              "{\"clientCorrelator\":\"testtrace\",\"transactionOperationStatus\":\"Pending\"}",
              "{\"clientCorrelator\":\"other\",\"transactionOperationStatus\":\"Pending\"}")) {
        server.reset();
        server
            .expect(
                requestTo(
                    PaymentConnections.CASH_TEST + "/263771234567/transactions/amount/testtrace"))
            .andExpect(method(HttpMethod.GET))
            .andExpect(header("Authorization", "Basic dXNlcjpwYXNz"))
            .andExpect(headerDoesNotExist("Cookie"))
            .andExpect(content().contentType(MediaType.APPLICATION_FORM_URLENCODED))
            .andExpect(content().string(""))
            .andRespond(withSuccess(body, MediaType.APPLICATION_JSON));
        var result = tester.check(wallet, true);
        assertThat(result.operation()).isEqualTo("GET /{merchant}/transactions/amount/{reference}");
        assertThat(result.passed())
            .isEqualTo(
                body.contains("Transaction not found")
                    || (body.contains("testtrace") && body.contains("Pending")));
        server.verify();
      }
    }
  }

  @Test
  void testCheckoutAcceptsTheExpectedMissingTransactionAsConnectivityOnly() {
    String merchant = "00000000-0000-0000-0000-000000000000";
    var card =
        new CbzIveriLiteProperties(
            true,
            "https://portal.host.iveri.com/Lite/Authorise.aspx",
            merchant,
            "secret",
            "USD",
            "",
            "",
            "",
            "");
    server
        .expect(anything())
        .andRespond(
            withSuccess(
                """
      <input name="Lite_Payment_Card_Status" type="hidden" value="-255">
      <input name="Lite_Result_Description" type="hidden" value="Invalid application">
      """,
                MediaType.TEXT_HTML));
    var rejected = tester.check(card, true);
    assertThat(rejected.passed()).isFalse();
    assertThat(rejected.response()).contains("iVeri status -255", "rejected");
    for (boolean testCheckout : List.of(true, false)) {
      for (String status : List.of("-255", "9", "private")) {
        server.reset();
        server
            .expect(anything())
            .andRespond(
                withSuccess(
                    """
        <input name="Lite_Merchant_ApplicationId" type="hidden" value="%s">
        <input name="Lite_Merchant_Trace" type="hidden" value="testtrace">
        <input name="Lite_Payment_Card_Status" type="hidden" value="%s">
        <input name="Lite_Result_Description" type="hidden" value="No Transaction found for [Lite_Merchant_ApplicationId: %s] [Lite_Merchant_Trace: testtrace]">
        """
                        .formatted(merchant, status, merchant),
                    MediaType.TEXT_HTML));
        var result = tester.check(card, testCheckout);
        assertThat(result.passed()).isEqualTo(testCheckout && status.equals("-255"));
        assertThat(result.httpStatus()).isEqualTo(200);
        assertThat(result.response()).doesNotContain("testtrace", merchant, "private", "secret");
        if (status.equals("-255")) {
          assertThat(result.response()).contains("iVeri status -255", "No transaction found");
          if (testCheckout) assertThat(result.response()).contains("expected", "connectivity only");
          else assertThat(result.response()).contains("could not verify");
        }
        if (status.equals("9")) assertThat(result.response()).contains("iVeri status 9");
      }
    }
  }

  @Test
  void cardRequiresARecognisableStatusReplyWithoutPostingAnyOrder() {
    var card =
        new CbzIveriLiteProperties(
            true,
            "https://portal.host.iveri.com/Lite/Authorise.aspx",
            "app",
            "secret",
            "USD",
            "",
            "",
            "",
            "");
    for (String description : List.of("Transaction not found", "Invalid application", "")) {
      server.reset();
      server
          .expect(requestTo("https://portal.host.iveri.com/Lite/AuthoriseInfo.aspx"))
          .andExpect(method(HttpMethod.POST))
          .andExpect(
              content().string("Lite_Merchant_ApplicationId=app&Lite_Merchant_Trace=testtrace"))
          .andRespond(
              withSuccess(
                  "<input name=\"Lite_Result_Description\" value=\"" + description + "\">",
                  MediaType.TEXT_HTML));
      assertThat(tester.check(card, true).passed())
          .isEqualTo(description.startsWith("Transaction"));
    }
    for (String trace : List.of("testtrace", "wrong")) {
      server.reset();
      server
          .expect(anything())
          .andRespond(
              withSuccess(
                  "<input name=\"Lite_Merchant_Trace\" value=\""
                      + trace
                      + "\"><input name=\"Lite_Payment_Card_Status\" value=\"0\">",
                  MediaType.TEXT_HTML));
      assertThat(tester.check(card, true).passed()).isEqualTo(trace.equals("testtrace"));
    }
    server.reset();
    server.expect(anything()).andRespond(withStatus(HttpStatus.FOUND));
    assertThat(tester.check(card, true).passed()).isFalse();
    server.reset();
    server
        .expect(anything())
        .andRespond(
            withSuccess(
                "<input name=\"Lite_Merchant_Trace\" value=\"testtrace\"><input name=\"Lite_Payment_Card_Status\" value=\"9\">",
                MediaType.TEXT_HTML));
    assertThat(tester.check(card, true).passed()).isFalse();
    server.reset();
    server.expect(anything()).andRespond(withStatus(HttpStatus.NOT_FOUND));
    assertThat(tester.check(card, true).passed()).isFalse();
    server.reset();
    server.expect(anything()).andRespond(withServerError());
    assertThat(tester.check(card, true).passed()).isFalse();
  }
}
