package zw.ac.uz.emhare.finance.payment.provider;

import java.math.BigDecimal;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.*;
import zw.ac.uz.emhare.finance.payment.domain.model.EcoCashAttempt;

@Component
public class EcoCashOnlinePayments {
  record Result(String state, String providerReference) {
    static Result pending() {
      return new Result("PENDING", null);
    }

    static Result hold() {
      return new Result("RECONCILIATION_REQUIRED", null);
    }
  }

  record ChargingInformation(BigDecimal amount, String currency) {}

  record PaymentAmount(ChargingInformation charginginformation) {}

  record ProviderReply(
      String clientCorrelator,
      String referenceCode,
      String endUserId,
      String ecocashReference,
      String transactionOperationStatus,
      String responseCode,
      String currencyCode,
      PaymentAmount paymentAmount) {}

  private final java.util.function.Supplier<EcoCashSettings> configuration;
  private final java.util.function.Supplier<RestClient.Builder> clientBuilder;

  @Autowired
  public EcoCashOnlinePayments(ApplicationPaymentDefaultsService defaults) {
    configuration = defaults::mobileSettings;
    clientBuilder = EcoCashOnlinePayments::timedClient;
  }

  private static RestClient.Builder timedClient() {
    var factory =
        new JdkClientHttpRequestFactory(
            HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(4))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build());
    factory.setReadTimeout(Duration.ofSeconds(12));
    return RestClient.builder().requestFactory(factory);
  }

  EcoCashOnlinePayments(EcoCashSettings settings, RestClient.Builder builder) {
    configuration = () -> settings;
    clientBuilder = () -> builder.clone();
  }

  private RestClient client(EcoCashSettings settings) {
    return clientBuilder
        .get()
        .baseUrl(settings.baseUrl() == null ? "" : settings.baseUrl().toString())
        .defaultHeaders(
            headers -> {
              if (settings.configured())
                headers.setBasicAuth(settings.username(), settings.password());
            })
        .build();
  }

  Result initiate(EcoCashAttempt attempt, String payerName) {
    var settings = configuration.get();
    if (!settings.supports(attempt.currency()))
      throw new IllegalStateException("EcoCash is unavailable for this currency.");
    String currency = "ZWG".equals(attempt.currency()) ? "ZiG" : "USD";
    var charges =
        Map.of("amount", attempt.amount(), "currency", currency, "description", "Application fee");
    var metadata =
        Map.of("channel", "WEB", "purchaseCategoryCode", "Online Payment", "onBeHalfOf", payerName);
    var body =
        Map.ofEntries(
            Map.entry("clientCorrelator", attempt.correlator()),
            Map.entry("referenceCode", attempt.referenceCode()),
            Map.entry("tranType", "MER"),
            Map.entry("endUserId", "263" + attempt.subscriber()),
            Map.entry("currencyCode", currency),
            Map.entry("notifyUrl", settings.notifyUrl().toString()),
            Map.entry("remarks", settings.merchantName()),
            Map.entry("transactionOperationStatus", "Charged"),
            Map.entry(
                "paymentAmount",
                Map.of("charginginformation", charges, "chargeMetaData", metadata)),
            Map.entry("merchantCode", settings.merchantCode()),
            Map.entry("merchantPin", settings.merchantPin()),
            Map.entry("merchantNumber", settings.merchantNumber()),
            Map.entry("countryCode", "ZW"),
            Map.entry("terminalID", settings.terminalId()),
            Map.entry("location", settings.location()),
            Map.entry("superMerchantName", settings.superMerchantName()),
            Map.entry("merchantName", settings.merchantName()));
    try {
      return evidence(
          attempt,
          client(settings)
              .post()
              .uri("/transactions/amount")
              .contentType(MediaType.APPLICATION_JSON)
              .body(body)
              .retrieve()
              .body(ProviderReply.class));
    } catch (RestClientResponseException failure) {
      return failure.getStatusCode().value() == 422 ? new Result("FAILED", null) : Result.pending();
    } catch (RestClientException failure) {
      return Result.pending();
    }
  }

  Result lookup(EcoCashAttempt attempt) {
    var settings = configuration.get();
    if (!settings.configured()) return Result.pending();
    try {
      return evidence(
          attempt,
          client(settings)
              .post()
              .uri(
                  "/{subscriber}/transactions/amount/{correlator}",
                  "263" + attempt.subscriber(),
                  attempt.correlator())
              .retrieve()
              .body(ProviderReply.class));
    } catch (RestClientException failure) {
      return Result.pending();
    }
  }

  private static boolean matchesCurrency(String currency, String actual) {
    return currency.equals("USD")
        ? "USD".equals(actual) || "840".equals(actual)
        : currency.equals("ZWG")
            && ("ZiG".equalsIgnoreCase(actual) || "932".equals(actual) || "ZWG".equals(actual));
  }

  private Result evidence(EcoCashAttempt attempt, ProviderReply reply) {
    if (reply == null) return Result.pending();
    if (!attempt.correlator().equals(reply.clientCorrelator())
        || !attempt.referenceCode().equals(reply.referenceCode())
        || !(attempt.subscriber().equals(reply.endUserId())
            || ("263" + attempt.subscriber()).equals(reply.endUserId()))) return Result.hold();
    if (reply.currencyCode() != null && !matchesCurrency(attempt.currency(), reply.currencyCode()))
      return Result.hold();
    if (reply.paymentAmount() != null) {
      var charged = reply.paymentAmount().charginginformation();
      if (charged == null
          || charged.amount() == null
          || attempt.amount().compareTo(charged.amount()) != 0
          || !matchesCurrency(attempt.currency(), charged.currency())) return Result.hold();
    }
    if ("Charged".equalsIgnoreCase(reply.transactionOperationStatus())
        && "00".equals(reply.responseCode())) {
      String reference = reply.ecocashReference();
      return reference == null || reference.isBlank() || reference.length() > 120
          ? Result.hold()
          : new Result("CONFIRMED", reference);
    }
    return Result.pending();
  }
}
