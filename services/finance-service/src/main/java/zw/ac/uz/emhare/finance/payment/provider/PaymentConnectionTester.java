package zw.ac.uz.emhare.finance.payment.provider;

import java.util.UUID;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Enquire about a fresh, deliberately unused reference. No checkout, charge or payment attempt is
 * created. Never surface raw provider responses or exceptions.
 *
 * @author Tinashe K
 */
@Component
class PaymentConnectionTester {
  private static final Pattern NOT_FOUND =
      Pattern.compile(
          "(?i)(?:transaction|merchant trace|transaction reference) (?:not found|does not exist)|no transaction found|cannot find transaction");
  private static final Pattern WEB_PAGE =
      Pattern.compile("(?i)<(?:!doctype\\s+html|html|head|body|form)\\b");
  private static final Pattern ACCESS_REJECTED =
      Pattern.compile(
          "(?i)access denied|unauthori[sz]ed|forbidden|authentication (?:failed|required)|invalid (?:application|credentials|user|password|merchant|token)|not authori[sz]ed|permission denied|request blocked");
  private final RestClient client;
  private final Supplier<String> reference;

  PaymentConnectionTester() {
    this(
        EcoCashOnlinePayments.timedClient().build(),
        () -> UUID.randomUUID().toString().replace("-", ""));
  }

  PaymentConnectionTester(RestClient client, Supplier<String> reference) {
    this.client = client;
    this.reference = reference;
  }

  PaymentConnectionResult check(CbzIveriLiteProperties card, boolean testCheckout) {
    String trace = reference.get();
    var form = new LinkedMultiValueMap<String, String>();
    form.add("Lite_Merchant_ApplicationId", card.applicationId().trim());
    form.add("Lite_Merchant_Trace", trace);
    return enquire(
        "POST /Lite/AuthoriseInfo.aspx",
        false,
        client
            .post()
            .uri(CbzIveriLiteTransactionStatusClient.authorisationInformationUrl(card.gatewayUrl()))
            .contentType(MediaType.APPLICATION_FORM_URLENCODED)
            .body(form),
        (operation, status, response) -> {
          var fields =
              CbzIveriLiteTransactionStatusClient.parseResponse(response.bodyTo(String.class));
          var description = fields.getOrDefault("Lite_Result_Description", "");
          var cardStatus = fields.getOrDefault("Lite_Payment_Card_Status", "");
          // The probe uses an unused trace. This reply proves reachability only and may echo
          // the application ID, so keep the raw description private in both environments.
          if (cardStatus.equals("-255")
              && description
                  .toLowerCase(java.util.Locale.ROOT)
                  .startsWith("no transaction found")) {
            return new PaymentConnectionResult(
                operation,
                testCheckout,
                status,
                testCheckout
                    ? "iVeri status -255 — No transaction found, as expected for an unused reference. This checks connectivity only. Use a test payment to verify the merchant setup."
                    : "iVeri status -255 — No transaction found. The gateway responded but could not verify the application ID. Confirm the ID and gateway with the acquiring bank.");
          }
          boolean matched =
              trace.equals(fields.get("Lite_Merchant_Trace")) && "0".equals(cardStatus);
          var result = statusReply(operation, status, description, matched);
          if (!result.passed() && cardStatus.matches("-?[0-9]{1,4}"))
            return new PaymentConnectionResult(
                operation, false, status, "iVeri status " + cardStatus + " — " + result.response());
          return result;
        });
  }

  PaymentConnectionResult check(EcoCashSettings wallet, boolean testCheckout) {
    // The developer sandbox uses GET with a local number. The USD/ZiG UAT contract uses
    // an empty POST with the country code. Neither request contains a payment instruction.
    boolean sandbox = PaymentConnections.CASH_SANDBOX.equals(wallet.baseUrl().toString());
    String operation = (sandbox ? "GET" : "POST") + " /{merchant}/transactions/amount/{reference}";
    var number = wallet.merchantNumber().trim().replaceFirst("^\\+", "").replaceFirst("^0", "263");
    if (number.matches("[0-9]{9}")) number = "263" + number;
    if (!number.matches("263[0-9]{9}"))
      return new PaymentConnectionResult(
          operation, false, null, "No request sent. Check the EcoCash merchant number.");
    String trace = reference.get();
    var url = wallet.baseUrl() + "/{number}/transactions/amount/{trace}";
    RestClient.RequestHeadersSpec<?> request =
        sandbox
            ? client.get().uri(url, number.substring(3), trace)
            : client
                .post()
                .uri(url, number, trace)
                .contentType(MediaType.APPLICATION_FORM_URLENCODED);
    return enquire(
        operation,
        true,
        request
            .headers(headers -> headers.setBasicAuth(wallet.username(), wallet.password()))
            .accept(MediaType.APPLICATION_JSON, MediaType.TEXT_PLAIN),
        (name, status, response) -> {
          // Read the body independently of Content-Type. UAT can return an empty body or
          // text/plain for an unknown reference. Never echo gateway text or identifiers.
          String body = java.util.Objects.toString(response.bodyTo(String.class), "").strip();
          if (body.isEmpty() || body.equals("null")) {
            boolean reachable = testCheckout && status == 200;
            return new PaymentConnectionResult(
                name,
                reachable,
                status,
                reachable
                    ? "EcoCash returned an empty response. This checks connectivity only. Use a test payment to verify the merchant setup."
                    : "EcoCash returned an empty response. No transaction status was confirmed.");
          }
          return walletReply(name, status, body, trace, testCheckout);
        });
  }

  private static PaymentConnectionResult walletReply(
      String operation, int status, String body, String trace, boolean testCheckout) {
    if (WEB_PAGE.matcher(body).find())
      return new PaymentConnectionResult(
          operation,
          false,
          status,
          "EcoCash returned a web page instead of a status reply. Check the endpoint and network access.");
    if (ACCESS_REJECTED.matcher(body).find())
      return new PaymentConnectionResult(
          operation,
          false,
          status,
          "EcoCash denied access. Check the saved credentials and merchant permissions.");

    String description = body;
    if (body.startsWith("{")) {
      var reply = JsonMapper.shared().readTree(body);
      var message = reply.path("message").asString("");
      var error = reply.path("error").asString("");
      description = missing(error) || message.isBlank() ? error : message;
      if (reply.isEmpty()
          || reply.has("clientCorrelator")
          || reply.has("transactionOperationStatus")) {
        boolean matched =
            trace.equals(reply.path("clientCorrelator").asString(""))
                && "Pending"
                    .equalsIgnoreCase(reply.path("transactionOperationStatus").asString(""));
        return statusReply(operation, status, description, matched);
      }
    }
    // A successful TEST enquiry can return provider-specific text for an unused reference.
    // Only the no-charge probe can use HTTP reachability. Payment evidence remains separate.
    if (testCheckout && status == 200 && !missing(description))
      return new PaymentConnectionResult(
          operation,
          true,
          status,
          "EcoCash responded without a transaction status for the unused reference. This checks connectivity only. Use a test payment to verify the merchant setup.");
    return statusReply(operation, status, description, false);
  }

  PaymentConnectionResult check(ZimSwitchSettings settings) {
    return enquire(
        "GET /v1/query",
        true,
        client
            .get()
            .uri(
                PaymentConnections.SWITCH_TEST
                    + "/v1/query?entityId={entity}&merchantTransactionId={trace}",
                settings.entityId(),
                reference.get())
            .headers(headers -> headers.setBearerAuth(settings.token()))
            .accept(MediaType.APPLICATION_JSON),
        (operation, status, response) -> {
          var code = response.bodyTo(JsonNode.class).path("result").path("code").asString("");
          if ("700.400.580".equals(code))
            return new PaymentConnectionResult(
                operation,
                true,
                status,
                "700.400.580 — No transaction found for the unused reference, as expected.");
          return new PaymentConnectionResult(
              operation,
              false,
              status,
              code.matches("[0-9]{3}\\.[0-9]{3}\\.[0-9]{3}")
                  ? "Unexpected gateway result code " + code
                  : "Unrecognised gateway result.");
        });
  }

  private static boolean missing(String description) {
    return NOT_FOUND.matcher(description.trim().replaceFirst("[.]$", "")).matches();
  }

  private static PaymentConnectionResult statusReply(
      String operation, int status, String description, boolean matched) {
    if (missing(description))
      return new PaymentConnectionResult(
          operation, true, status, "No transaction found for the unused reference, as expected.");
    if (matched)
      return new PaymentConnectionResult(
          operation, true, status, "Gateway returned the matching reference and expected status.");
    String reason =
        switch (description.trim().toLowerCase(java.util.Locale.ROOT)) {
          case "invalid application", "invalid application id" ->
              "Gateway rejected the application ID.";
          case "invalid credentials", "access denied" ->
              "Gateway denied access. Check the saved credentials.";
          default -> "Unexpected reply. The gateway did not confirm the unused reference.";
        };
    return new PaymentConnectionResult(operation, false, status, reason);
  }

  @FunctionalInterface
  private interface ReplyReader {
    PaymentConnectionResult read(
        String operation,
        int status,
        RestClient.RequestHeadersSpec.ConvertibleClientHttpResponse response);
  }

  private static PaymentConnectionResult enquire(
      String operation,
      boolean acceptsNotFound,
      RestClient.RequestHeadersSpec<?> request,
      ReplyReader reader) {
    try {
      return request.exchange(
          (unused, response) -> {
            int status = response.getStatusCode().value();
            if (status != 200 && (status != 404 || !acceptsNotFound)) {
              String reason =
                  switch (status) {
                    case 401, 403 ->
                        "Gateway denied access. Check credentials and merchant permissions.";
                    case 429 -> "Gateway rate limit reached. Retry later.";
                    default ->
                        "Gateway rejected the enquiry. Check the endpoint and provider availability.";
                  };
              return new PaymentConnectionResult(operation, false, status, reason);
            }
            try {
              return reader.read(operation, status, response);
            } catch (RuntimeException unreadable) {
              return new PaymentConnectionResult(
                  operation,
                  false,
                  status,
                  "Empty or unreadable gateway response. Check the endpoint.");
            }
          });
    } catch (org.springframework.web.client.ResourceAccessException failure) {
      String reason =
          switch (failure.getCause()) {
            case java.net.SocketTimeoutException timeout -> "Gateway timed out.";
            case java.net.http.HttpTimeoutException timeout -> "Gateway timed out.";
            case javax.net.ssl.SSLException tls ->
                "Secure gateway connection failed. Check the certificate.";
            default -> "Gateway unreachable. Check the network and endpoint.";
          };
      return new PaymentConnectionResult(operation, false, null, reason);
    }
  }
}
