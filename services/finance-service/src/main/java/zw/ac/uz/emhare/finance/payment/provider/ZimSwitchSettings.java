package zw.ac.uz.emhare.finance.payment.provider;

import java.util.*;

/**
 * @author Tinashe K
 */
record ZimSwitchSettings(Map<String, String> values, boolean test) {
  String entityId() {
    return values.get("entityId");
  }

  String token() {
    return values.get("accessToken");
  }

  Map<String, String> connection() {
    return PaymentConnections.switchConnection(values);
  }

  boolean enabled() {
    return test && Boolean.parseBoolean(values.get("enabled"));
  }

  boolean ready() {
    return enabled()
        && !connection().get("brands").isBlank()
        && values.keySet().containsAll(Set.of("accessToken", "entityId"));
  }

  @Override
  public String toString() {
    return "ZimSwitchSettings";
  }
}
