package zw.ac.uz.emhare.finance.payment.provider;

import java.util.UUID;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;

/**
 * Enquire about a fresh, deliberately unused reference. No checkout, charge or payment attempt is
 * created. Never surface a provider response or exception.
 *
 * @author Tinashe K
 */
@Component
class PaymentConnectionTester {
  private static final Pattern NOT_FOUND =
      Pattern.compile(
          "(?i)(?:transaction|merchant trace|transaction reference) (?:not found|does not exist)|no transaction found|cannot find transaction");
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

  boolean check(CbzIveriLiteProperties card) {
    return safely(
        () -> {
          String trace = reference.get();
          var form = new LinkedMultiValueMap<String, String>();
          form.add("Lite_Merchant_ApplicationId", card.applicationId().trim());
          form.add("Lite_Merchant_Trace", trace);
          var response =
              client
                  .post()
                  .uri(
                      CbzIveriLiteTransactionStatusClient.authorisationInformationUrl(
                          card.gatewayUrl()))
                  .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                  .body(form)
                  .retrieve()
                  .toEntity(String.class);
          if (!response.getStatusCode().is2xxSuccessful()) return false;
          var fields = CbzIveriLiteTransactionStatusClient.parseResponse(response.getBody());
          return missing(fields.getOrDefault("Lite_Result_Description", ""))
              || (trace.equals(fields.get("Lite_Merchant_Trace"))
                  && "0".equals(fields.get("Lite_Payment_Card_Status")));
        });
  }

  boolean check(EcoCashSettings wallet) {
    return safely(
        () -> {
          var number =
              wallet.merchantNumber().trim().replaceFirst("^\\+", "").replaceFirst("^0", "263");
          if (number.matches("[0-9]{9}")) number = "263" + number;
          if (!number.matches("263[0-9]{9}")) return false;
          var trace = reference.get();
          var reply =
              enquiry(
                  client
                      .post()
                      .uri(
                          wallet.baseUrl() + "/{number}/transactions/amount/{trace}", number, trace)
                      .headers(
                          headers -> headers.setBasicAuth(wallet.username(), wallet.password())));
          return missing(reply.path("message").asString(""))
              || missing(reply.path("error").asString(""))
              || (trace.equals(reply.path("clientCorrelator").asString(""))
                  && "Pending"
                      .equalsIgnoreCase(reply.path("transactionOperationStatus").asString("")));
        });
  }

  boolean check(ZimSwitchSettings settings) {
    return safely(
        () -> {
          var reply =
              enquiry(
                  client
                      .get()
                      .uri(
                          PaymentConnections.SWITCH_TEST
                              + "/v1/query?entityId={entity}&merchantTransactionId={trace}",
                          settings.entityId(),
                          reference.get())
                      .headers(headers -> headers.setBearerAuth(settings.token())));
          return "700.400.580".equals(reply.path("result").path("code").asString(""));
        });
  }

  private static JsonNode enquiry(RestClient.RequestHeadersSpec<?> request) {
    return request
        .accept(MediaType.APPLICATION_JSON)
        .exchange(
            (unused, response) -> {
              int status = response.getStatusCode().value();
              if (status != 200 && status != 404)
                throw new IllegalStateException("Provider rejected the enquiry.");
              return response.bodyTo(JsonNode.class);
            });
  }

  private static boolean missing(String description) {
    return NOT_FOUND.matcher(description.trim().replaceFirst("[.]$", "")).matches();
  }

  private static boolean safely(java.util.function.BooleanSupplier action) {
    try {
      return action.getAsBoolean();
    } catch (RuntimeException failure) {
      return false;
    }
  }
}
