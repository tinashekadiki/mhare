package zw.ac.uz.emhare.finance.payment.provider;

import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import zw.ac.uz.emhare.finance.payment.domain.model.ApplicationPaymentDefaults;
import zw.ac.uz.emhare.finance.payment.infrastructure.persistence.ApplicationPaymentDefaultsRepository;

/**
 * @author Tinashe K
 */
@Service
public class ApplicationPaymentDefaultsService {
  private final ApplicationPaymentDefaultsRepository repository;
  private final CbzIveriLiteProperties card;
  private final EcoCashSettings mobile;

  private final PaymentCredentialStore credentials;

  @org.springframework.beans.factory.annotation.Value("${emhare.payments.test-checkout:false}")
  private boolean testCheckout;

  public ApplicationPaymentDefaultsService(
      ApplicationPaymentDefaultsRepository repository,
      CbzIveriLiteProperties card,
      EcoCashSettings mobile,
      PaymentCredentialStore credentials) {
    this.repository = repository;
    this.card = card;
    this.mobile = mobile;
    this.credentials = credentials;
  }

  public record Settings(
      Set<String> available,
      Set<String> active,
      long version,
      UUID id,
      boolean credentialsWritable,
      Map<String, MethodSettings> methods) {}

  public record MethodSettings(
      Set<String> supportedCurrencies,
      Set<String> currencies,
      UUID logoDocumentId,
      Set<String> configuredKeys,
      boolean environmentReady,
      Map<String, String> connection) {}

  private static final Set<String> CARD_KEYS = Set.of("applicationId", "sharedSecret");
  private static final Set<String> MOBILE_KEYS =
      Set.of(
          "username",
          "password",
          "merchantCode",
          "merchantPin",
          "merchantNumber",
          "terminalId",
          "location",
          "superMerchantName",
          "merchantName");

  private ApplicationPaymentDefaults row() {
    return repository.findFirstByOrderByIdAsc();
  }

  public Settings current() {
    return settings(row());
  }

  private static Set<String> currencies(String selected, Set<String> supported) {
    if (selected == null) return supported;
    var result = new HashSet<>(Arrays.asList(selected.split(",")));
    result.retainAll(supported);
    return result;
  }

  private Set<String> supportedCard() {
    String currency = card.transactionCurrencyCode();
    return currency != null && currency.trim().matches("[A-Za-z]{3}")
        ? Set.of(currency.trim().toUpperCase(Locale.ROOT))
        : Set.of();
  }

  private Set<String> supportedMobile() {
    return mobile.currencies() == null
        ? Set.of()
        : mobile.currencies().stream()
            .filter(Set.of("USD", "ZWG")::contains)
            .collect(java.util.stream.Collectors.toSet());
  }

  private static Set<String> present(String... pairs) {
    var set = new HashSet<String>();
    for (int index = 0; index < pairs.length; index += 2)
      if (pairs[index + 1] != null && !pairs[index + 1].isBlank()) set.add(pairs[index]);
    return set;
  }

  private Settings settings(ApplicationPaymentDefaults row) {
    var c = cardSettings(row);
    var m = mobileSettings(row);
    var z = switchSettings(row);
    var cards = testCheckout ? PaymentConnections.CURRENCIES : supportedCard();
    var wallets = supportedMobile();
    var cardConfig =
        new MethodSettings(
            cards,
            row.cardCurrencies() == null
                ? supportedCard()
                : currencies(row.cardCurrencies(), cards),
            row.cardLogo(),
            present("applicationId", c.applicationId(), "sharedSecret", c.sharedSecret()),
            c.endpointsReady(),
            PaymentConnections.card(c));
    var mobileConfig =
        new MethodSettings(
            wallets,
            currencies(row.mobileCurrencies(), wallets),
            row.mobileLogo(),
            present(
                "username",
                m.username(),
                "password",
                m.password(),
                "merchantCode",
                m.merchantCode(),
                "merchantPin",
                m.merchantPin(),
                "merchantNumber",
                m.merchantNumber(),
                "terminalId",
                m.terminalId(),
                "location",
                m.location(),
                "superMerchantName",
                m.superMerchantName(),
                "merchantName",
                m.merchantName()),
            m.endpointReady(),
            PaymentConnections.wallet(m));
    var switchConfig =
        new MethodSettings(
            testCheckout ? PaymentConnections.CURRENCIES : Set.of(),
            currencies(Objects.toString(row.switchCurrencies(), ""), PaymentConnections.CURRENCIES),
            row.switchLogo(),
            present("entityId", z.entityId(), "accessToken", z.token()),
            z.enabled(),
            z.connection());
    var available = new HashSet<String>();
    if (c.ready() && !cardConfig.currencies().isEmpty()) available.add("IVERI");
    if (m.configured() && !mobileConfig.currencies().isEmpty()) available.add("ECOCASH");
    if (z.ready() && !switchConfig.currencies().isEmpty()) available.add("ZIMSWITCH");
    var active = new HashSet<>(available);
    if (!row.allowsSwitch()) active.remove("ZIMSWITCH");
    if (!row.allowsCard()) active.remove("IVERI");
    if (!row.allowsEcoCash()) active.remove("ECOCASH");
    return new Settings(
        available,
        active,
        row.getVersion(),
        row.getId(),
        credentials.available(),
        Map.of("IVERI", cardConfig, "ECOCASH", mobileConfig, "ZIMSWITCH", switchConfig));
  }

  @Transactional
  public Settings update(Set<String> active, long version) {
    var row = row();
    if (!settings(row).available().containsAll(active))
      throw new IllegalArgumentException("Only fully configured payment methods can be activated.");
    row.enableSwitch(active.contains("ZIMSWITCH"));
    row.configure(active.contains("IVERI"), active.contains("ECOCASH"), version);
    return settings(repository.saveAndFlush(row));
  }

  @Transactional
  public Settings updateMethod(
      String code,
      Set<String> currencies,
      UUID logo,
      Map<String, String> replacements,
      long version) {
    return updateMethod(code, currencies, logo, replacements, Map.of(), version);
  }

  @Transactional
  public Settings updateMethod(
      String code,
      Set<String> currencies,
      UUID logo,
      Map<String, String> replacements,
      Map<String, String> connection,
      long version) {
    var row = row();
    var previous = settings(row);
    var method = previous.methods().get(code);
    if (version != row.getVersion())
      throw new IllegalStateException("Payment settings changed. Refresh before saving.");
    if (method == null || !method.supportedCurrencies().containsAll(currencies))
      throw new IllegalArgumentException("Unsupported method or currency.");
    if ("IVERI".equals(code) && currencies.size() > 1)
      throw new IllegalArgumentException("Choose one currency for this iVeri application ID.");
    PaymentConnections.validate(code, connection, method.connection(), testCheckout);
    String selected = String.join(",", new TreeSet<>(currencies));
    boolean active =
        previous.active().contains(code)
            && !currencies.isEmpty()
            && !"false".equals(connection.get("enabled"));
    switch (code) {
      case "IVERI" -> {
        var encrypted = merge(code, row.cardCredentials(), CARD_KEYS, replacements, connection);
        row.configureCard(encrypted, selected, logo, active);
      }
      case "ECOCASH" ->
          row.configureMobile(
              merge(code, row.mobileCredentials(), MOBILE_KEYS, replacements, connection),
              selected,
              logo,
              active);
      default -> {
        row.configureSwitch(
            merge(
                code,
                row.switchCredentials(),
                Set.of("entityId", "accessToken"),
                replacements,
                connection),
            selected,
            logo,
            active);
      }
    }
    var updated = settings(row);
    if (active && !updated.available().contains(code))
      throw new IllegalArgumentException("Complete the required settings before saving.");
    return settings(repository.saveAndFlush(row));
  }

  private String merge(
      String code,
      String old,
      Set<String> allowed,
      Map<String, String> replacements,
      Map<String, String> connection) {
    if (replacements.isEmpty() && connection.isEmpty()) return old;
    if (!allowed.containsAll(replacements.keySet())
        || replacements.values().stream()
            .anyMatch(
                value ->
                    value == null
                        || value.isBlank()
                        || value.length() > 1024
                        || value.chars().anyMatch(Character::isISOControl)))
      throw new IllegalArgumentException("Supply valid provider credentials.");
    if (replacements.containsKey("applicationId")
        && !CbzIveriLiteProperties.validApplicationId(replacements.get("applicationId")))
      throw new IllegalArgumentException("Enter a valid iVeri application ID.");
    var values = new HashMap<>(credentials.read(code, old));
    values.putAll(replacements);
    values.putAll(connection);
    return credentials.protect(code, values);
  }

  CbzIveriLiteProperties cardSettings() {
    return cardSettings(row());
  }

  private CbzIveriLiteProperties cardSettings(ApplicationPaymentDefaults row) {
    if (row.cardCredentials() == null) return card;
    var values = credentials.read("IVERI", row.cardCredentials());
    return new CbzIveriLiteProperties(
        Boolean.parseBoolean(values.getOrDefault("enabled", Boolean.toString(card.enabled()))),
        values.getOrDefault("gatewayUrl", card.gatewayUrl()),
        values.getOrDefault("applicationId", card.applicationId()),
        values.getOrDefault("sharedSecret", card.sharedSecret()),
        row.cardCurrencies() == null || row.cardCurrencies().isBlank()
            ? card.transactionCurrencyCode()
            : row.cardCurrencies(),
        values.getOrDefault("successfulUrl", card.successfulUrl()),
        values.getOrDefault("failUrl", card.failUrl()),
        values.getOrDefault("tryLaterUrl", card.tryLaterUrl()),
        values.getOrDefault("errorUrl", card.errorUrl()));
  }

  EcoCashSettings mobileSettings() {
    return mobileSettings(row());
  }

  private EcoCashSettings mobileSettings(ApplicationPaymentDefaults row) {
    if (row.mobileCredentials() == null) return mobile;
    var v = credentials.read("ECOCASH", row.mobileCredentials());
    return new EcoCashSettings(
        Boolean.parseBoolean(v.getOrDefault("enabled", Boolean.toString(mobile.enabled()))),
        v.containsKey("baseUrl") ? java.net.URI.create(v.get("baseUrl")) : mobile.baseUrl(),
        v.containsKey("notifyUrl") ? java.net.URI.create(v.get("notifyUrl")) : mobile.notifyUrl(),
        v.getOrDefault("username", mobile.username()),
        v.getOrDefault("password", mobile.password()),
        v.getOrDefault("merchantCode", mobile.merchantCode()),
        v.getOrDefault("merchantPin", mobile.merchantPin()),
        v.getOrDefault("merchantNumber", mobile.merchantNumber()),
        v.getOrDefault("terminalId", mobile.terminalId()),
        v.getOrDefault("location", mobile.location()),
        v.getOrDefault("superMerchantName", mobile.superMerchantName()),
        v.getOrDefault("merchantName", mobile.merchantName()),
        mobile.currencies());
  }

  boolean cardAvailable(String currency) {
    var row = row();
    return row.allowsCard()
        && cardSettings(row).ready()
        && (row.cardCurrencies() == null
                ? supportedCard()
                : currencies(row.cardCurrencies(), PaymentConnections.CURRENCIES))
            .contains(currency);
  }

  boolean mobileAvailable(String currency) {
    var row = row();
    return row.allowsEcoCash()
        && mobileSettings(row).supports(currency)
        && currencies(row.mobileCurrencies(), supportedMobile()).contains(currency);
  }

  private ZimSwitchSettings switchSettings(ApplicationPaymentDefaults row) {
    return new ZimSwitchSettings(
        row.switchCredentials() == null
            ? Map.of()
            : credentials.read("ZIMSWITCH", row.switchCredentials()),
        testCheckout);
  }

  ZimSwitchSettings switchSettings() {
    return switchSettings(row());
  }

  public boolean switchAvailable(String currency) {
    var row = row();
    return row.allowsSwitch()
        && switchSettings(row).ready()
        && currencies(row.switchCurrencies(), PaymentConnections.CURRENCIES).contains(currency);
  }

  public Map<String, UUID> logos(boolean cardAvailable, boolean mobileAvailable) {
    return logos(cardAvailable, mobileAvailable, false);
  }

  public Map<String, UUID> logos(
      boolean cardAvailable, boolean mobileAvailable, boolean switchAvailable) {
    var row = row();
    var logos = new HashMap<String, UUID>();
    if (cardAvailable && row.cardLogo() != null) logos.put("IVERI", row.cardLogo());
    if (mobileAvailable && row.mobileLogo() != null) logos.put("ECOCASH", row.mobileLogo());
    if (switchAvailable && row.switchLogo() != null) logos.put("ZIMSWITCH", row.switchLogo());
    return logos;
  }
}
