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
      PaymentAmount paymentAmount) {}

  private final EcoCashSettings settings;
  private final RestClient client;

  @Autowired
  public EcoCashOnlinePayments(EcoCashSettings settings) {
    this(settings, timedClient());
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
    this.settings = settings;
    this.client =
        builder
            .baseUrl(settings.baseUrl() == null ? "" : settings.baseUrl().toString())
            .defaultHeaders(
                headers -> {
                  if (settings.configured())
                    headers.setBasicAuth(settings.username(), settings.password());
                })
            .build();
  }

  Result initiate(EcoCashAttempt attempt) {
    if (!settings.supports(attempt.currency()))
      throw new IllegalStateException("EcoCash is unavailable for this currency.");
    var charges =
        Map.of(
            "amount",
            attempt.amount(),
            "currency",
            attempt.currency(),
            "description",
            "Application fee");
    var metadata =
        Map.of(
            "channel",
            "WEB",
            "purchaseCategoryCode",
            "Online Payment",
            "onBeHalfOf",
            settings.superMerchantName());
    var body =
        Map.ofEntries(
            Map.entry("clientCorrelator", attempt.correlator()),
            Map.entry("referenceCode", attempt.referenceCode()),
            Map.entry("tranType", "MER"),
            Map.entry("endUserId", attempt.subscriber()),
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
          client
              .post()
              .uri("/transactions/amount/")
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
    if (!settings.configured()) return Result.pending();
    try {
      return evidence(
          attempt,
          client
              .get()
              .uri(
                  "/{subscriber}/transactions/amount/{correlator}",
                  attempt.subscriber(),
                  attempt.correlator())
              .retrieve()
              .body(ProviderReply.class));
    } catch (RestClientException failure) {
      return Result.pending();
    }
  }

  private Result evidence(EcoCashAttempt attempt, ProviderReply reply) {
    if (reply == null) return Result.pending();
    if (!attempt.correlator().equals(reply.clientCorrelator())
        || !attempt.referenceCode().equals(reply.referenceCode())
        || !attempt.subscriber().equals(reply.endUserId())) return Result.hold();
    if (reply.paymentAmount() != null) {
      var charged = reply.paymentAmount().charginginformation();
      if (charged == null
          || charged.amount() == null
          || attempt.amount().compareTo(charged.amount()) != 0
          || !attempt.currency().equals(charged.currency())) return Result.hold();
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
