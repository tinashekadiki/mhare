package zw.ac.uz.emhare.finance.payment.provider;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.test.util.ReflectionTestUtils;
import zw.ac.uz.emhare.finance.payment.domain.model.ApplicationPaymentReference;
import zw.ac.uz.emhare.finance.payment.infrastructure.persistence.ApplicationPaymentDefaultsRepository;
import zw.ac.uz.emhare.finance.payment.infrastructure.persistence.ApplicationPaymentReferenceRepository;
import zw.ac.uz.emhare.finance.payment.provider.infrastructure.persistence.ApplicationPaymentProviderAttemptRepository;
import zw.ac.uz.emhare.finance.payment.provider.infrastructure.persistence.model.ApplicationPaymentProviderAttempt;

/**
 * @author Tinashe K
 */
class CbzIveriLiteCheckoutServiceTest {

  @Test
  void generatesTheOfficialIveriTransactionTokenExample() {
    String token =
        CbzIveriLiteCheckoutService.transactionToken(
            "AFcWxV2NG9W4",
            1471358394L,
            "{435407B0-8A28-4152-9649-A932423F72EB}",
            "4130",
            "joedoe@mail.com");

    assertEquals(
        "1471358394:be3350759bb0e41d1ac4a0b906ff9e1063bebbfc014753b713f0d3c49609ce44", token);
  }

  @Test
  void keepsOnlinePaymentUnavailableUntilEveryMerchantSettingIsPresent() {
    CbzIveriLiteCheckoutService service =
        new CbzIveriLiteCheckoutService(
            Mockito.mock(ApplicationPaymentReferenceRepository.class),
            Mockito.mock(ApplicationPaymentProviderAttemptRepository.class),
            Clock.systemUTC(),
            mock(ApplicationPaymentDefaultsService.class));

    assertFalse(service.paymentOptions("USD").onlinePayment().available());
    assertEquals(
        "Online card payment is not yet available.",
        service.paymentOptions("USD").onlinePayment().availabilityMessage());
  }

  @Test
  void derivesTheContainedCheckoutUrlFromTheConfiguredGateway() {
    assertEquals(
        "https://portal.host.iveri.com/Lite/LiteBox",
        CbzIveriLiteCheckoutService.embeddedCheckoutUrl(
            "https://portal.host.iveri.com/Lite/Authorise.aspx"));
  }

  @Test
  void allowsCheckoutWithoutATransactionTokenWhenBackofficeVerificationIsDisabled() {
    CbzIveriLiteProperties properties =
        new CbzIveriLiteProperties(
            true,
            "https://portal.host.iveri.com/Lite/Authorise.aspx",
            "02ac7a05-da50-430a-bdcf-38318efd4651",
            "",
            "USD",
            "https://apply.uz.ac.zw/api/finance/application-payment-returns/successful",
            "https://apply.uz.ac.zw/api/finance/application-payment-returns/failed",
            "https://apply.uz.ac.zw/api/finance/application-payment-returns/try-later",
            "https://apply.uz.ac.zw/api/finance/application-payment-returns/error");

    assertTrue(properties.ready());
    assertFalse(properties.transactionTokenEnabled());
  }

  @Test
  void derivesTheTrustedReturnMessageOriginFromTheConfiguredCallback() {
    assertEquals(
        "https://apply.uz.ac.zw",
        CbzIveriLiteCheckoutService.returnMessageOrigin(
            "https://apply.uz.ac.zw/api/finance/application-payment-returns/successful"));
  }

  @Test
  void includesEveryMandatoryLiveLiteBoxField() {
    UUID applicationId = UUID.randomUUID();
    UUID keycloakUserId = UUID.randomUUID();
    ApplicationPaymentReference paymentReference = mock(ApplicationPaymentReference.class);
    when(paymentReference.getSourceApplicationId()).thenReturn(applicationId);
    when(paymentReference.getAmountDue()).thenReturn(new BigDecimal("25.00"));
    when(paymentReference.getCurrencyCode()).thenReturn("USD");
    when(paymentReference.reserveAttemptReference()).thenReturn("A2700001/1");
    when(paymentReference.getStatusCode()).thenReturn("PENDING");
    when(paymentReference.isOwnedByKeycloakUser(keycloakUserId)).thenReturn(true);
    ApplicationPaymentReferenceRepository paymentReferenceRepository =
        mock(ApplicationPaymentReferenceRepository.class);
    when(paymentReferenceRepository.lockByApplicationId(applicationId))
        .thenReturn(Optional.of(paymentReference));
    ApplicationPaymentProviderAttemptRepository attemptRepository =
        mock(ApplicationPaymentProviderAttemptRepository.class);
    when(attemptRepository.saveAndFlush(any()))
        .thenAnswer(
            invocation -> {
              ApplicationPaymentProviderAttempt attempt = invocation.getArgument(0);
              ReflectionTestUtils.setField(attempt, "id", UUID.randomUUID());
              return attempt;
            });
    var defaults = mock(ApplicationPaymentDefaultsService.class);
    when(defaults.cardSettings()).thenReturn(configuredProperties());
    when(defaults.cardAvailable("USD")).thenReturn(true);
    CbzIveriLiteCheckoutService service =
        new CbzIveriLiteCheckoutService(
            paymentReferenceRepository,
            attemptRepository,
            Clock.fixed(Instant.parse("2026-08-10T08:00:00Z"), ZoneOffset.UTC),
            defaults);
    assertTrue(service.paymentOptions("USD").onlinePayment().available());
    assertFalse(service.paymentOptions("ZWG").onlinePayment().available());

    var checkout = service.startCheckout(applicationId, keycloakUserId, "applicant@example.com");

    assertEquals("EMH", checkout.formParameters().get("Lite_ConsumerOrderID_PreFix"));
    assertEquals("A2700001/1", checkout.formParameters().get("Ecom_ConsumerOrderID"));
    assertEquals("2500", checkout.formParameters().get("Lite_Order_Amount"));
    assertEquals("USD", checkout.formParameters().get("Lite_Currency_AlphaCode"));
    when(paymentReference.getCurrencyCode()).thenReturn("ZWG");
    when(defaults.cardAvailable("ZWG")).thenReturn(true);
    var local = service.startCheckout(applicationId, keycloakUserId, "applicant@example.com");
    assertEquals("ZWG", local.formParameters().get("Lite_Currency_AlphaCode"));
    assertEquals("2500", local.formParameters().get("Lite_Order_Amount"));
    assertEquals(
        "applicant@example.com", checkout.formParameters().get("Ecom_BillTo_Online_Email"));
  }

  private CbzIveriLiteProperties configuredProperties() {
    return new CbzIveriLiteProperties(
        true,
        "https://portal.host.iveri.com/Lite/Authorise.aspx",
        "02ac7a05-da50-430a-bdcf-38318efd4651",
        "",
        "USD",
        "https://localhost:8080/api/finance/application-payment-returns/successful",
        "https://localhost:8080/api/finance/application-payment-returns/failed",
        "https://localhost:8080/api/finance/application-payment-returns/try-later",
        "https://localhost:8080/api/finance/application-payment-returns/error");
  }

  @Test
  void cardRequiresCompleteConfigurationAndMatchingCurrency() {
    var repository =
        mock(
            zw.ac.uz.emhare.finance.payment.infrastructure.persistence
                .ApplicationPaymentDefaultsRepository.class);
    var row = new zw.ac.uz.emhare.finance.payment.domain.model.ApplicationPaymentDefaults();
    when(repository.findFirstByOrderByIdAsc()).thenReturn(row);
    var mobile = mock(EcoCashSettings.class);
    var settings =
        new ApplicationPaymentDefaultsService(
            repository,
            configuredProperties(),
            mobile,
            mock(PaymentCredentialStore.class),
            mock(PaymentConnectionTester.class));
    assertFalse(settings.current().available().contains("IVERI"));
    assertThrows(
        IllegalStateException.class, () -> settings.testConnection("IVERI", row.getVersion()));
    assertFalse(settings.cardAvailable("USD"));
    row.configure(true, false, row.getVersion());
    assertFalse(settings.cardAvailable("USD"));
    assertFalse(settings.cardAvailable("ZWG"));
    assertFalse(settings.current().active().contains("IVERI"));
    var card = configuredProperties();
    for (String url :
        new String[] {
          null,
          "http://bank.test",
          "https://user@bank.test",
          "https://bank.test/#anchor",
          "https://",
          "invalid url"
        }) {
      var invalid =
          new CbzIveriLiteProperties(
              true,
              url,
              card.applicationId(),
              "",
              "USD",
              card.successfulUrl(),
              card.failUrl(),
              card.tryLaterUrl(),
              card.errorUrl());
      assertFalse(
          new ApplicationPaymentDefaultsService(
                  repository,
                  invalid,
                  mobile,
                  mock(PaymentCredentialStore.class),
                  mock(PaymentConnectionTester.class))
              .cardAvailable("USD"));
    }
  }

  @Test
  void refusesToReserveAttemptsWhenTheFeeOrConfigurationIsIneligible() {
    var fees = mock(ApplicationPaymentReferenceRepository.class);
    var attempts = mock(ApplicationPaymentProviderAttemptRepository.class);
    var defaults = mock(ApplicationPaymentDefaultsService.class);
    var fee = mock(ApplicationPaymentReference.class);
    var id = UUID.randomUUID();
    var user = UUID.randomUUID();
    var card = configuredProperties();
    var service = new CbzIveriLiteCheckoutService(fees, attempts, Clock.systemUTC(), defaults);
    when(defaults.cardSettings()).thenReturn(mock(CbzIveriLiteProperties.class), card);
    var disabled = new CbzIveriLiteCheckoutService(fees, attempts, Clock.systemUTC(), defaults);
    assertThrows(
        IllegalStateException.class, () -> disabled.startCheckout(id, user, "a@example.test"));
    assertThrows(
        IllegalArgumentException.class, () -> service.startCheckout(id, user, "a@example.test"));
    when(fees.lockByApplicationId(id)).thenReturn(Optional.of(fee));
    assertThrows(
        IllegalArgumentException.class, () -> service.startCheckout(id, user, "a@example.test"));
    when(fee.isOwnedByKeycloakUser(user)).thenReturn(true);
    when(fee.getStatusCode()).thenReturn("PAID", "PENDING");
    assertThrows(
        IllegalStateException.class, () -> service.startCheckout(id, user, "a@example.test"));
    assertThrows(
        IllegalStateException.class, () -> service.startCheckout(id, user, "a@example.test"));
    Mockito.verify(fee, Mockito.never()).reserveAttemptReference();
    Mockito.verifyNoInteractions(attempts);
  }

  @Test
  void handlesInvalidMerchantDetailsAndSchemeLessUrls() {
    var card = configuredProperties();
    String url = card.gatewayUrl();
    for (String id : new String[] {null, "", "garbage"}) {
      assertFalse(
          new CbzIveriLiteProperties(true, url, id, null, "USD", url, url, url, url).ready());
    }
    for (String currency : new String[] {null, "", "1", "USDollars"}) {
      assertFalse(
          new CbzIveriLiteProperties(
                  true, url, card.applicationId(), null, currency, url, url, url, url)
              .ready());
    }
    for (String invalid : new String[] {"relative", "https:/missing-host"}) {
      assertThrows(
          IllegalArgumentException.class,
          () -> CbzIveriLiteCheckoutService.embeddedCheckoutUrl(invalid));
      assertThrows(
          IllegalArgumentException.class,
          () -> CbzIveriLiteCheckoutService.returnMessageOrigin(invalid));
    }
    var mobile = mock(EcoCashSettings.class);
    var repository = mock(ApplicationPaymentDefaultsRepository.class);
    when(repository.findFirstByOrderByIdAsc())
        .thenReturn(new zw.ac.uz.emhare.finance.payment.domain.model.ApplicationPaymentDefaults());
    when(mobile.configured()).thenReturn(true);
    when(mobile.currencies()).thenReturn(null, java.util.Set.of());
    var defaults =
        new ApplicationPaymentDefaultsService(
            repository,
            card,
            mobile,
            mock(PaymentCredentialStore.class),
            mock(PaymentConnectionTester.class));
    assertFalse(defaults.current().available().contains("ECOCASH"));
    assertFalse(defaults.current().available().contains("ECOCASH"));
    assertFalse(defaults.mobileAvailable("USD"));
  }
}
