package zw.ac.uz.emhare.finance.payment.provider;

import java.util.*;

/** Approved routes for credential-bearing requests and browser redirects. @author Tinashe K */
final class PaymentConnections {
  static final String SWITCH_TEST = "https://eu-test.oppwa.com";
  static final Set<String> CURRENCIES = Set.of("USD", "ZWG");
  static final String CASH_TEST =
      "https://payonline.econet.co.zw/ecocashGateway-preprod/payment/v1";
  static final String CASH_SANDBOX = "https://developers.ecocash.co.zw/sandbox/payment/v1";

  static Map<String, String> card(CbzIveriLiteProperties card) {
    return Map.of(
        "enabled",
        Boolean.toString(card.enabled()),
        "gatewayUrl",
        safe(card.gatewayUrl()),
        "successfulUrl",
        safe(card.successfulUrl()),
        "failUrl",
        safe(card.failUrl()),
        "tryLaterUrl",
        safe(card.tryLaterUrl()),
        "errorUrl",
        safe(card.errorUrl()));
  }

  static Map<String, String> wallet(EcoCashSettings wallet) {
    return Map.of(
        "enabled",
        Boolean.toString(wallet.enabled()),
        "baseUrl",
        safe(wallet.baseUrl()),
        "notifyUrl",
        safe(wallet.notifyUrl()));
  }

  private static String safe(Object value) {
    String address = Objects.toString(value, "");
    return address.matches("https://[a-zA-Z0-9.-]+(:[0-9]+)?/[a-zA-Z0-9._/-]+") ? address : "";
  }

  static Map<String, String> switchConnection(Map<String, String> values) {
    return Map.of(
        "gatewayUrl",
        SWITCH_TEST,
        "brands",
        values.getOrDefault("brands", ""),
        "testMode",
        values.getOrDefault("testMode", "INTERNAL"),
        "enabled",
        values.getOrDefault("enabled", "false"));
  }

  static void validate(
      String method, Map<String, String> input, Map<String, String> approved, boolean test) {
    input.forEach(
        (field, value) -> {
          boolean valid =
              approved.containsKey(field)
                  && value != null
                  && switch (field) {
                    case "enabled" -> Set.of("true", "false").contains(value);
                    case "brands" ->
                        value.isEmpty() || value.matches("[A-Z0-9_]{1,32}( [A-Z0-9_]{1,32}){0,9}");
                    case "testMode" -> Set.of("INTERNAL", "EXTERNAL").contains(value);
                    case "gatewayUrl" ->
                        test && method.equals("IVERI")
                            ? Set.of(
                                    "https://portal.host.iveri.com/Lite/Authorise.aspx",
                                    "https://portal.nedsecure.co.za/Lite/Authorise.aspx")
                                .contains(value)
                            : value.equals(approved.get(field));
                    case "baseUrl" ->
                        test
                            ? Set.of(CASH_TEST, CASH_SANDBOX).contains(value)
                            : value.equals(approved.get(field));
                    default -> value.equals(approved.get(field));
                  };
          if (!valid)
            throw new IllegalArgumentException(
                "Use the approved " + method + " connection settings.");
        });
  }
}
