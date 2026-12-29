package zw.ac.uz.emhare.finance.payment.provider;

import java.util.HashSet;
import java.util.Set;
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

  public ApplicationPaymentDefaultsService(
      ApplicationPaymentDefaultsRepository repository,
      CbzIveriLiteProperties card,
      EcoCashSettings mobile) {
    this.repository = repository;
    this.card = card;
    this.mobile = mobile;
  }

  public record Settings(Set<String> available, Set<String> active, long version) {}

  private Settings settings(ApplicationPaymentDefaults row) {
    var available = new HashSet<String>();
    if (card.ready()) available.add("IVERI");
    if (mobile.configured() && mobile.currencies() != null && !mobile.currencies().isEmpty())
      available.add("ECOCASH");
    var active = new HashSet<>(available);
    if (!row.allowsCard()) active.remove("IVERI");
    if (!row.allowsEcoCash()) active.remove("ECOCASH");
    return new Settings(available, active, row.getVersion());
  }

  public Settings current() {
    return settings(repository.findFirstByOrderByIdAsc());
  }

  @Transactional
  public Settings update(Set<String> active, long version) {
    var row = repository.findFirstByOrderByIdAsc();
    if (!settings(row).available().containsAll(active))
      throw new IllegalArgumentException("Only fully configured payment methods can be activated.");
    row.configure(active.contains("IVERI"), active.contains("ECOCASH"), version);
    return settings(repository.saveAndFlush(row));
  }

  boolean cardAvailable(String currency) {
    return card.ready()
        && card.transactionCurrencyCode().trim().equalsIgnoreCase(currency)
        && repository.findFirstByOrderByIdAsc().allowsCard();
  }

  boolean mobileAvailable(String currency) {
    return mobile.supports(currency) && repository.findFirstByOrderByIdAsc().allowsEcoCash();
  }
}
