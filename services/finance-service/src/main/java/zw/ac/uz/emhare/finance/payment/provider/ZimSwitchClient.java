package zw.ac.uz.emhare.finance.payment.provider;

import java.math.BigDecimal;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Set;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.*;

/** OPPWA TEST only. Never follow a redirect carrying merchant credentials. @author Tinashe K */
@Component
class ZimSwitchClient {
  private final RestClient client;

  ZimSwitchClient() {
    var factory =
        new JdkClientHttpRequestFactory(
            HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(4))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build());
    factory.setReadTimeout(Duration.ofSeconds(12));
    client = build(RestClient.builder().requestFactory(factory));
  }

  ZimSwitchClient(RestClient.Builder builder) {
    client = build(builder);
  }

  private static RestClient build(RestClient.Builder builder) {
    return builder.baseUrl(PaymentConnections.SWITCH_TEST).build();
  }

  record Checkout(String id, String integrity) {}

  record Outcome(String code) {}

  record Transaction(
      String id,
      String merchantTransactionId,
      String currency,
      BigDecimal amount,
      String paymentType,
      Outcome result) {}

  Checkout prepare(
      ZimSwitchSettings settings, String reference, BigDecimal amount, String currency) {
    var form = new LinkedMultiValueMap<String, String>();
    form.add("entityId", settings.entityId());
    form.add("amount", amount.toPlainString());
    form.add("currency", currency);
    form.add("paymentType", "DB");
    form.add("merchantTransactionId", reference);
    form.add("integrity", "true");
    form.add("testMode", settings.connection().get("testMode"));
    try {
      var checkout =
          client
              .post()
              .uri("/v1/checkouts")
              .headers(h -> h.setBearerAuth(settings.token()))
              .contentType(MediaType.APPLICATION_FORM_URLENCODED)
              .body(form)
              .retrieve()
              .body(Checkout.class);
      if (checkout != null
          && checkout.id() != null
          && checkout.id().matches("[A-Za-z0-9_.-]{1,255}")
          && checkout.integrity() != null
          && checkout.integrity().matches("sha(256|384|512)-[a-zA-Z0-9+/]{43,86}={0,2}"))
        return checkout;
    } catch (RestClientException unavailable) {
      /* Sanitise provider errors. */
    }
    throw new IllegalStateException("ZimSwitch could not start a secure checkout.");
  }

  String verify(
      ZimSwitchSettings settings,
      String checkoutId,
      String reference,
      BigDecimal amount,
      String currency) {
    try {
      var reply =
          client
              .get()
              .uri(
                  "/v1/checkouts/{checkout}/payment?entityId={entity}",
                  checkoutId,
                  settings.entityId())
              .headers(h -> h.setBearerAuth(settings.token()))
              .retrieve()
              .body(Transaction.class);
      if (reply != null
          && reply.result() != null
          && reply.result().code() != null
          && Set.of("000.000.000", "000.100.110", "000.100.111", "000.100.112")
              .contains(reply.result().code())
          && "DB".equals(reply.paymentType())
          && reference.equals(reply.merchantTransactionId())
          && currency.equals(reply.currency())
          && reply.amount() != null
          && amount.compareTo(reply.amount()) == 0
          && reply.id() != null
          && !reply.id().isBlank()) return reply.id();
    } catch (RestClientException unavailable) {
      /* A failed enquiry never confirms a payment. */
    }
    return null;
  }
}
