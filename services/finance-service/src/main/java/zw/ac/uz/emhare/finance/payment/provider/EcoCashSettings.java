package zw.ac.uz.emhare.finance.payment.provider;

import java.net.URI;
import java.util.Set;
import java.util.stream.Stream;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("emhare.payments.ecocash")
public record EcoCashSettings(
    boolean enabled,
    URI baseUrl,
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
    return enabled
        && baseUrl != null
        && "https".equalsIgnoreCase(baseUrl.getScheme())
        && baseUrl.getHost() != null
        && baseUrl.getUserInfo() == null
        && baseUrl.getQuery() == null
        && baseUrl.getFragment() == null;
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
    return configured() && currencies != null && currencies.contains(currency);
  }

  @Override
  public String toString() {
    return "EcoCashSettings[enabled=" + enabled + "]";
  }
}
