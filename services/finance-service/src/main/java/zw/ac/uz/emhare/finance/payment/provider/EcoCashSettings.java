package zw.ac.uz.emhare.finance.payment.provider;

import java.net.URI;
import java.util.Set;
import java.util.stream.Stream;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("emhare.payments.ecocash")
public record EcoCashSettings(
    boolean enabled,
    URI baseUrl,
    URI notifyUrl,
    String username,
    String password,
    String merchantCode,
    String merchantPin,
    String merchantNumber,
    String terminalId,
    String location,
    String superMerchantName,
    String merchantName,
    Set<String> currencies) {
  boolean endpointReady() {
    return enabled && secure(baseUrl) && secure(notifyUrl);
  }

  private static boolean secure(URI endpoint) {
    return endpoint != null
        && "https".equalsIgnoreCase(endpoint.getScheme())
        && endpoint.getHost() != null
        && endpoint.getUserInfo() == null
        && endpoint.getQuery() == null
        && endpoint.getFragment() == null;
  }

  public boolean configured() {
    return endpointReady()
        && Stream.of(
                username,
                password,
                merchantCode,
                merchantPin,
                merchantNumber,
                terminalId,
                location,
                superMerchantName,
                merchantName)
            .allMatch(value -> value != null && !value.isBlank());
  }

  public boolean supports(String currency) {
    return configured()
        && currencies != null
        && currencies.contains(currency)
        && Set.of("USD", "ZWG").contains(currency);
  }

  @Override
  public String toString() {
    return "EcoCashSettings[enabled=" + enabled + "]";
  }
}
