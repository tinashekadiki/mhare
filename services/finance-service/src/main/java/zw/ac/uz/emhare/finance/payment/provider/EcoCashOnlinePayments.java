package zw.ac.uz.emhare.finance.payment.provider;

import java.math.BigDecimal;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.*;
import zw.ac.uz.emhare.finance.payment.domain.model.EcoCashAttempt;

@Component
public class EcoCashOnlinePayments {
  private static final Logger log = LoggerFactory.getLogger(EcoCashOnlinePayments.class);
  private static final Pattern HTML =
      Pattern.compile("(?i)<(?:!doctype\\s+html|html|head|body)\\b");
  private static final Pattern REJECTION =
      Pattern.compile(
          "(?i)request rejected|requested url was rejected|access denied|request blocked");
  private static final Pattern SUPPORT_ID =
      Pattern.compile(
          "(?i)\\bsupport\\s+id(?:\\s+is)?\\s*[:#]?\\s*(?:<(?:b|strong)>\\s*)?([0-9]{8,32})\\b");
  // Copy the gateway's own rejection markup and wording. Never log arbitrary reflected text,
  // links, scripts, form values, or request parameters from a provider page.
  private static final Pattern REJECTION_FRAGMENT =
      Pattern.compile(
          "(?i)</?(?:html|head|title|body|p|strong|b|a)>|<br\\s*/?>|<!doctype html>"
              + "|<a href=['\"]javascript:history\\.back\\(\\);?['\"]>|\\[Go Back\\]"
              + "|(?:The )?requested URL was rejected|Request Rejected|Request blocked|Access denied"
              + "|Please consult with your administrator|(?:Your )?"
              + SUPPORT_ID.pattern()
              + "|[ .!]+");
  private boolean logTestRejections;

  @Autowired
  void configureDiagnostics(org.springframework.core.env.Environment environment) {
    logTestRejections = environment.matchesProfiles("ecocash-uat");
  }

  private static final Set<String> PROVIDER_STATUSES =
      Set.of(
          "CHARGED",
          "PENDING",
          "PENDING SUBSCRIBER VALIDATION",
          "FAILED",
          "CANCELLED",
          "REJECTED",
          "EXPIRED",
          "REVERSED",
          "REFUNDED",
          "COMPLETED");

  record Result(String state, String providerReference, boolean verifiedSubscriberPause) {
    Result(String state, String providerReference) {
      this(state, providerReference, false);
    }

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

  static RestClient.Builder timedClient() {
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
    return send(
        attempt,
        "charge",
        false,
        client(settings)
            .post()
            .uri("/transactions/amount")
            .contentType(MediaType.APPLICATION_JSON)
            .body(body));
  }

  Result lookup(EcoCashAttempt attempt) {
    var settings = configuration.get();
    if (!settings.configured())
      return observed(attempt, "enquiry", null, "NOT_CONFIGURED", null, Result.pending());
    return send(
        attempt,
        "enquiry",
        PaymentConnections.CASH_TEST.equals(settings.baseUrl().toString()),
        enquiryRequest(
            clientBuilder.get().build(),
            settings,
            "263" + attempt.subscriber(),
            attempt.correlator()));
  }

  static HttpMethod enquiryMethod(EcoCashSettings settings) {
    // The two approved TEST gateways use GET. Retain the existing contract for other endpoints.
    return Set.of(PaymentConnections.CASH_TEST, PaymentConnections.CASH_SANDBOX)
            .contains(settings.baseUrl().toString())
        ? HttpMethod.GET
        : HttpMethod.POST;
  }

  static RestClient.RequestHeadersSpec<?> enquiryRequest(
      RestClient client, EcoCashSettings settings, String internationalNumber, String correlator) {
    boolean sandbox = PaymentConnections.CASH_SANDBOX.equals(settings.baseUrl().toString());
    var request =
        client
            .method(enquiryMethod(settings))
            .uri(
                settings.baseUrl() + "/{subscriber}/transactions/amount/{correlator}",
                sandbox ? internationalNumber.substring(3) : internationalNumber,
                correlator)
            .headers(headers -> headers.setBasicAuth(settings.username(), settings.password()));
    if (PaymentConnections.CASH_TEST.equals(settings.baseUrl().toString()))
      request.contentType(MediaType.APPLICATION_FORM_URLENCODED);
    return request;
  }

  private Result send(
      EcoCashAttempt attempt,
      String operation,
      boolean preproductionEnquiry,
      RestClient.RequestHeadersSpec<?> request) {
    try {
      return request.exchange(
          (unused, response) -> {
            var status = response.getStatusCode();
            int httpStatus = status.value();
            if (!status.is2xxSuccessful()) {
              var result =
                  httpStatus == 422 && operation.equals("charge")
                      ? new Result("FAILED", null)
                      : Result.pending();
              return observed(attempt, operation, httpStatus, "HTTP_ERROR", null, result);
            }
            ProviderReply reply;
            try {
              reply = response.bodyTo(ProviderReply.class);
            } catch (UnknownContentTypeException unsupported) {
              String body = unsupported.getResponseBodyAsString();
              String category = "UNSUPPORTED_CONTENT";
              if (HTML.matcher(body).find())
                category = REJECTION.matcher(body).find() ? "HTML_REJECTED" : "HTML";
              if (logTestRejections
                  && operation.equals("enquiry")
                  && category.equals("HTML_REJECTED")) logRejectionPage(attempt, httpStatus, body);
              return observed(attempt, operation, httpStatus, category, null, Result.pending());
            } catch (RestClientException unreadable) {
              return observed(attempt, operation, httpStatus, "UNREADABLE", null, Result.pending());
            }
            return observed(
                attempt,
                operation,
                httpStatus,
                reply == null ? "EMPTY" : "PROVIDER_REPLY",
                reply,
                evidence(attempt, reply, preproductionEnquiry));
          });
    } catch (RestClientException failure) {
      String reason =
          switch (failure.getCause()) {
            case null -> "REQUEST_FAILED";
            case java.net.SocketTimeoutException timeout -> "TIMEOUT";
            case java.net.http.HttpTimeoutException timeout -> "TIMEOUT";
            default -> "REQUEST_FAILED";
          };
      return observed(attempt, operation, null, reason, null, Result.pending());
    }
  }

  private static void logRejectionPage(EcoCashAttempt attempt, int httpStatus, String body) {
    String page = body.substring(0, Math.min(body.length(), 8192)).replaceAll("\\p{Cntrl}", " ");
    var support = SUPPORT_ID.matcher(page);
    var fragments = REJECTION_FRAGMENT.matcher(page);
    var html = new StringBuilder();
    int offset = 0;
    while (fragments.find()) {
      if (fragments.start() > offset) html.append("[redacted]");
      html.append(fragments.group());
      offset = fragments.end();
    }
    if (offset < page.length()) html.append("[redacted]");
    log.info(
        "EcoCash TEST operation=enquiry attemptId={} httpStatus={} supportId={} rejectionHtml={}",
        attempt.getId(),
        httpStatus,
        support.find() ? support.group(1) : "unknown",
        html);
  }

  // Log only bounded protocol values. Provider bodies, URLs and exceptions can contain payer data.
  private static Result observed(
      EcoCashAttempt attempt,
      String operation,
      Integer httpStatus,
      String category,
      ProviderReply reply,
      Result result) {
    String status = reply == null ? null : reply.transactionOperationStatus();
    String code = reply == null ? null : reply.responseCode();
    log.info(
        "EcoCash operation={} attemptId={} httpStatus={} category={} providerStatus={} responseCode={} result={}",
        operation,
        attempt.getId(),
        httpStatus,
        category,
        status != null && PROVIDER_STATUSES.contains(status.toUpperCase(java.util.Locale.ROOT))
            ? status
            : "unknown",
        code != null && code.matches("[0-9]{2,3}|PAUSED|FAILED|SUCCESS|EXPIRED|REJECTED|CANCELLED")
            ? code
            : "unknown",
        result.state());
    return result;
  }

  private static boolean matchesCurrency(String currency, String actual) {
    return currency.equals("USD")
        ? "USD".equals(actual) || "840".equals(actual)
        : currency.equals("ZWG")
            && ("ZiG".equalsIgnoreCase(actual) || "932".equals(actual) || "ZWG".equals(actual));
  }

  private Result evidence(
      EcoCashAttempt attempt, ProviderReply reply, boolean preproductionEnquiry) {
    if (reply == null) return Result.pending();
    // On UAT, GET echoes the unique client correlator in both reference fields.
    // Require a complete amount and currency match for this alternate representation.
    boolean echoedCorrelator =
        preproductionEnquiry
            && attempt.correlator().equals(reply.referenceCode())
            && reply.paymentAmount() != null;
    if (!attempt.correlator().equals(reply.clientCorrelator())
        || (!attempt.referenceCode().equals(reply.referenceCode()) && !echoedCorrelator)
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
    if ("PENDING SUBSCRIBER VALIDATION".equals(reply.transactionOperationStatus())
        && "PAUSED".equals(reply.responseCode())
        && reply.paymentAmount() != null
        && reply.ecocashReference() == null) return new Result("PENDING", null, true);
    boolean charged =
        "Charged".equalsIgnoreCase(reply.transactionOperationStatus())
            && "00".equals(reply.responseCode());
    boolean failed =
        "FAILED".equalsIgnoreCase(reply.transactionOperationStatus())
            && "FAILED".equals(reply.responseCode());
    if (charged || failed) {
      String reference = reply.ecocashReference();
      return reference == null || reference.isBlank() || reference.length() > 120
          ? Result.hold()
          : new Result(charged ? "CONFIRMED" : "FAILED", reference);
    }
    return Result.pending();
  }
}
