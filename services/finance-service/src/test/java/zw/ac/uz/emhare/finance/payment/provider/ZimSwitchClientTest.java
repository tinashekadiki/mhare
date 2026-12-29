package zw.ac.uz.emhare.finance.payment.provider;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

import java.math.BigDecimal;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/**
 * @author Tinashe K
 */
class ZimSwitchClientTest {
  final RestClient.Builder builder = RestClient.builder();
  final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
  final ZimSwitchSettings settings =
      new ZimSwitchSettings(
          Map.of(
              "enabled",
              "true",
              "accessToken",
              "mock-token",
              "entityId",
              "mock-id",
              "brands",
              "LOCAL"),
          true);
  final BigDecimal amount = new BigDecimal("25.00");
  final ZimSwitchClient client = new ZimSwitchClient(builder);

  @Test
  void preparesOnlyIntegrityProtectedTestCheckouts() {
    for (String body :
        new String[] {
          "{\"id\":\"/\"}",
          "{\"id\":\"check\"}",
          "{}",
          "",
          "{\"id\":\"in.valid\",\"integrity\":\"bad\"}",
          "{\"id\":\"check-1\",\"integrity\":\"sha384-" + "X".repeat(64) + "\"}"
        }) {
      server.reset();
      server
          .expect(requestTo("https://eu-test.oppwa.com/v1/checkouts"))
          .andExpect(header("Authorization", "Bearer mock-token"))
          .andExpect(
              content()
                  .string(
                      org.hamcrest.Matchers.containsString("merchantTransactionId=A2700001%2F1")))
          .andRespond(withSuccess(body, MediaType.APPLICATION_JSON));
      if (body.contains("sha384"))
        assertThat(client.prepare(settings, "A2700001/1", amount, "USD").id()).isEqualTo("check-1");
      else
        assertThatThrownBy(() -> client.prepare(settings, "A2700001/1", amount, "USD"))
            .isInstanceOf(IllegalStateException.class);
      server.verify();
    }
  }

  @Test
  void validatesEvidenceAndHoldsUnknownOrIncompleteOutcomes() {
    String good =
        """
 {"paymentType":"DB","currency":"USD","amount":"25.00","merchantTransactionId":"A2700001","result":{"code":"000.000.000"},"id":"bank-payment"}
""";
    for (String body :
        new String[] {
          good,
          good.replace("25.00", "20"),
          good.replace("USD", "ZWG"),
          good.replace("DB", "RF"),
          good.replace("A2700001", "other"),
          good.replace("000.000.000", "800.000.000"),
          good.replace("bank-payment", ""),
          good.replace("amount", "ignored"),
          good.replace("code", "other"),
          good.replace("\"id\"", "\"other\""),
          "{}",
          ""
        }) {
      server.reset();
      server
          .expect(requestTo("https://eu-test.oppwa.com/v1/checkouts/XYZ/payment?entityId=mock-id"))
          .andExpect(header("Authorization", "Bearer mock-token"))
          .andRespond(withSuccess(body, MediaType.APPLICATION_JSON));
      assertThat(client.verify(settings, "XYZ", "A2700001", amount, "USD"))
          .isEqualTo(body.equals(good) ? "bank-payment" : null);
      server.verify();
    }
  }

  @Test
  void refusesMissingKeysUnknownTestSettingsAndFailedEnquiries() {
    assertThat(new ZimSwitchClient()).isNotNull();
    assertThat(new ZimSwitchSettings(settings.values(), false).ready()).isFalse();
    assertThat(new ZimSwitchSettings(Map.of("enabled", "true"), true).ready()).isFalse();
    assertThat(new ZimSwitchSettings(Map.of("enabled", "true", "brands", "TEST"), true).ready())
        .isFalse();
    var approved = Map.of("baseUrl", PaymentConnections.CASH_TEST, "brands", "TEST");
    PaymentConnections.validate("ECOCASH", approved, approved, false);
    PaymentConnections.validate("ZIMSWITCH", Map.of("brands", ""), approved, true);
    assertThatThrownBy(
            () ->
                PaymentConnections.validate(
                    "ECOCASH", Map.of("baseUrl", "http://other"), approved, false))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(
            () ->
                PaymentConnections.validate(
                    "ECOCASH", java.util.Collections.singletonMap("baseUrl", null), approved, true))
        .isInstanceOf(IllegalArgumentException.class);
    server
        .expect(requestTo("https://eu-test.oppwa.com/v1/checkouts"))
        .andRespond(withServerError());
    server
        .expect(requestTo("https://eu-test.oppwa.com/v1/checkouts/XYZ/payment?entityId=mock-id"))
        .andRespond(withServerError());
    assertThatThrownBy(() -> client.prepare(settings, "A2700001", amount, "USD"))
        .isInstanceOf(IllegalStateException.class);
    assertThat(client.verify(settings, "XYZ", "A2700001", amount, "USD")).isNull();
    server.verify();
  }

  @Test
  void allowsOnlyPublishedZimbabweCardGatewaysForTest() {
    var hosted = Map.of("gatewayUrl", "https://portal.host.iveri.com/Lite/Authorise.aspx");
    var bank = Map.of("gatewayUrl", "https://portal.nedsecure.co.za/Lite/Authorise.aspx");
    PaymentConnections.validate("IVERI", bank, hosted, true);
    PaymentConnections.validate("IVERI", hosted, bank, true);
    PaymentConnections.validate("IVERI", hosted, hosted, false);
    assertThatThrownBy(() -> PaymentConnections.validate("IVERI", bank, hosted, false))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(
            () ->
                PaymentConnections.validate(
                    "ZIMSWITCH", bank, Map.of("gatewayUrl", PaymentConnections.SWITCH_TEST), true))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(
            () ->
                PaymentConnections.validate(
                    "IVERI",
                    Map.of("gatewayUrl", "https://portal.host.iveri.com/other"),
                    hosted,
                    true))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
