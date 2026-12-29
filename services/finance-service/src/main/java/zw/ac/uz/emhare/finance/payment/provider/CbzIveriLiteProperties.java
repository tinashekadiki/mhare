package zw.ac.uz.emhare.finance.payment.provider;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @author Tinashe K
 */
@ConfigurationProperties("emhare.payments.cbz-iveri-lite")
public record CbzIveriLiteProperties(
    boolean enabled,
    String gatewayUrl,
    String applicationId,
    String sharedSecret,
    String transactionCurrencyCode,
    String successfulUrl,
    String failUrl,
    String tryLaterUrl,
    String errorUrl) {

  public boolean ready() {
    return enabled
        && hasText(applicationId)
        && applicationId
            .trim()
            .matches("[{]?[0-9a-fA-F]{8}(-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}[}]?")
        && hasText(transactionCurrencyCode)
        && transactionCurrencyCode.trim().matches("[a-zA-Z]{3}")
        && java.util.stream.Stream.of(gatewayUrl, successfulUrl, failUrl, tryLaterUrl, errorUrl)
            .allMatch(this::secureEndpoint);
  }

  private boolean secureEndpoint(String value) {
    if (!hasText(value)) return false;
    try {
      var uri = java.net.URI.create(value.trim());
      return "https".equalsIgnoreCase(uri.getScheme())
          && uri.getHost() != null
          && uri.getUserInfo() == null
          && uri.getFragment() == null;
    } catch (IllegalArgumentException invalid) {
      return false;
    }
  }

  public boolean transactionTokenEnabled() {
    return hasText(sharedSecret);
  }

  private boolean hasText(String value) {
    return value != null && !value.isBlank();
  }
}
