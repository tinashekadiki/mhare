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
  private final PaymentConnectionTester tester;

  @org.springframework.beans.factory.annotation.Value("${emhare.payments.test-checkout:false}")
  private boolean testCheckout;

  public ApplicationPaymentDefaultsService(
      ApplicationPaymentDefaultsRepository repository,
      CbzIveriLiteProperties card,
      EcoCashSettings mobile,
      PaymentCredentialStore credentials,
      PaymentConnectionTester tester) {
    this.tester = tester;
    this.repository = repository;
    this.card = card;
    this.mobile = mobile;
    this.credentials = credentials;
  }

  public record Settings(
      Set<String> configured,
      Set<String> available,
      Set<String> active,
      long version,
      UUID id,
      boolean credentialsWritable,
      Map<String, MethodSettings> methods,
      PaymentConnectionResult testResult) {}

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
    return settings(row, null);
  }

  private Settings settings(ApplicationPaymentDefaults row, PaymentConnectionResult result) {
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
    var configured = new HashSet<String>();
    if (c.ready() && !cardConfig.currencies().isEmpty()) configured.add("IVERI");
    if (m.configured() && !mobileConfig.currencies().isEmpty()) configured.add("ECOCASH");
    if (z.ready() && !switchConfig.currencies().isEmpty()) configured.add("ZIMSWITCH");
    var methods = Map.of("IVERI", cardConfig, "ECOCASH", mobileConfig, "ZIMSWITCH", switchConfig);
    var available = new HashSet<>(configured);
    available.removeIf(
        code ->
            !fingerprint(code, methods.get(code), c, m, z)
                .equals(credentials.read(code, encryptedSettings(row, code)).get(VERIFIED)));
    var active = new HashSet<>(available);
    if (!row.allowsSwitch()) active.remove("ZIMSWITCH");
    if (!row.allowsCard()) active.remove("IVERI");
    if (!row.allowsEcoCash()) active.remove("ECOCASH");
    return new Settings(
        configured,
        available,
        active,
        row.getVersion(),
        row.getId(),
        credentials.available(),
        methods,
        result);
  }

  @Transactional
  public Settings update(Set<String> active, long version) {
    var row = row();
    if (!settings(row).available().containsAll(active))
      throw new IllegalArgumentException(
          "Test each configured payment method successfully before activation.");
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
    PaymentConnections.validate(code, connection, method.connection(), testCheckout);
    String selected = String.join(",", new TreeSet<>(currencies));
    boolean changed =
        !currencies.equals(method.currencies())
            || !replacements.isEmpty()
            || !method.connection().entrySet().containsAll(connection.entrySet());
    var allowed =
        switch (code) {
          case "IVERI" -> CARD_KEYS;
          case "ECOCASH" -> MOBILE_KEYS;
          default -> Set.of("entityId", "accessToken");
        };
    var encrypted =
        merge(code, encryptedSettings(row, code), allowed, replacements, connection, changed);
    configure(row, code, encrypted, selected, logo, !changed && previous.active().contains(code));
    return settings(repository.saveAndFlush(row));
  }

  private static final String VERIFIED = "_verifiedConnection";

  private static String encryptedSettings(ApplicationPaymentDefaults row, String code) {
    return switch (code) {
      case "IVERI" -> row.cardCredentials();
      case "ECOCASH" -> row.mobileCredentials();
      default -> row.switchCredentials();
    };
  }

  private static void configure(
      ApplicationPaymentDefaults row,
      String code,
      String encrypted,
      String selected,
      UUID logo,
      boolean active) {
    switch (code) {
      case "IVERI" -> row.configureCard(encrypted, selected, logo, active);
      case "ECOCASH" -> row.configureMobile(encrypted, selected, logo, active);
      default -> row.configureSwitch(encrypted, selected, logo, active);
    }
  }

  // The proof stays inside the authenticated credential envelope. Include deployment
  // overrides so that rotating a key outside Finance also requires another test.
  private String fingerprint(
      String code,
      MethodSettings method,
      CbzIveriLiteProperties c,
      EcoCashSettings m,
      ZimSwitchSettings z) {
    var fields = new ArrayList<String>();
    fields.add(code);
    fields.add(Boolean.toString(testCheckout));
    fields.add(String.join(",", new TreeSet<>(method.currencies())));
    fields.addAll(new TreeMap<>(method.connection()).values());
    switch (code) {
      case "IVERI" ->
          Collections.addAll(
              fields,
              c.applicationId(),
              c.sharedSecret(),
              c.gatewayUrl(),
              c.successfulUrl(),
              c.failUrl(),
              c.tryLaterUrl(),
              c.errorUrl());
      case "ECOCASH" ->
          Collections.addAll(
              fields,
              m.username(),
              m.password(),
              m.merchantCode(),
              m.merchantPin(),
              m.merchantNumber(),
              m.terminalId(),
              m.location(),
              m.superMerchantName(),
              m.merchantName(),
              m.baseUrl().toString(),
              m.notifyUrl().toString());
      default -> Collections.addAll(fields, z.entityId(), z.token());
    }
    try {
      var digest = java.security.MessageDigest.getInstance("SHA-256");
      for (String field : fields) {
        var bytes = Objects.toString(field, "").getBytes(java.nio.charset.StandardCharsets.UTF_8);
        digest.update(java.nio.ByteBuffer.allocate(4).putInt(bytes.length).array());
        digest.update(bytes);
      }
      return HexFormat.of().formatHex(digest.digest());
    } catch (java.security.NoSuchAlgorithmException impossible) {
      throw new IllegalStateException(impossible);
    }
  }

  @Transactional
  public Settings testConnection(String code, long version) {
    var row = row();
    if (version != row.getVersion())
      throw new IllegalStateException("Payment settings changed. Refresh before testing.");
    var previous = settings(row);
    if (!previous.configured().contains(code))
      throw new IllegalArgumentException("Complete and save the payment settings before testing.");
    if (!credentials.available())
      throw new IllegalStateException("The Finance credential key is unavailable.");
    var method = previous.methods().get(code);
    var c = cardSettings(row);
    var m = mobileSettings(row);
    var z = switchSettings(row);
    var result =
        switch (code) {
          case "IVERI" -> tester.check(c, testCheckout);
          case "ECOCASH" -> tester.check(m, testCheckout);
          default -> tester.check(z);
        };
    // A status enquiry tests connectivity. Settlement still requires provider verification.
    if (!result.passed() && Integer.valueOf(200).equals(result.httpStatus())) {
      result =
          new PaymentConnectionResult(
              result.operation(),
              true,
              result.httpStatus(),
              "Gateway reachable. This checks connectivity only. " + result.response());
    }
    var values = new HashMap<>(credentials.read(code, encryptedSettings(row, code)));
    if (result.passed()) values.put(VERIFIED, fingerprint(code, method, c, m, z));
    else values.remove(VERIFIED);
    configure(
        row,
        code,
        credentials.protect(code, values),
        String.join(",", new TreeSet<>(method.currencies())),
        method.logoDocumentId(),
        result.passed() && previous.active().contains(code));
    return settings(repository.saveAndFlush(row), result);
  }

  private String merge(
      String code,
      String old,
      Set<String> allowed,
      Map<String, String> replacements,
      Map<String, String> connection,
      boolean changed) {
    if (!changed && connection.isEmpty()) return old;
    if (old == null && replacements.isEmpty() && connection.isEmpty()) return null;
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
    if (changed) values.remove(VERIFIED);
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
        // The connector's default is a single code. Checkout sends the fee's own currency.
        row.cardCurrencies() != null && row.cardCurrencies().matches("[A-Z]{3}")
            ? row.cardCurrencies()
            : card.transactionCurrencyCode(),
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

  public record PaymentMethod(String code, Set<String> currencies, UUID logoDocumentId) {}

  public List<PaymentMethod> activeMethods() {
    var settings = current();
    return settings.active().stream()
        .sorted()
        .map(
            code -> {
              var method = settings.methods().get(code);
              return new PaymentMethod(
                  code, new TreeSet<>(method.currencies()), method.logoDocumentId());
            })
        .toList();
  }

  private boolean activeFor(String code, String currency) {
    return activeMethods().stream()
        .anyMatch(method -> method.code().equals(code) && method.currencies().contains(currency));
  }

  boolean cardAvailable(String currency) {
    return activeFor("IVERI", currency);
  }

  boolean mobileAvailable(String currency) {
    return activeFor("ECOCASH", currency);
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
    return activeFor("ZIMSWITCH", currency);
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
