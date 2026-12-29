package zw.ac.uz.emhare.admissions.application;

import jakarta.transaction.Transactional;
import org.springframework.stereotype.Service;
import zw.ac.uz.emhare.admissions.domain.model.ApplicationNumberDefaults;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ApplicationNumberDefaultsRepository;

/**
 * @author Tinashe K
 */
@Service
public class ApplicationNumberDefaultsService {
  private final ApplicationNumberDefaultsRepository repository;

  public ApplicationNumberDefaultsService(ApplicationNumberDefaultsRepository repository) {
    this.repository = repository;
  }

  public record Settings(String prefix, int sequenceDigits, long version) {
    private Settings(ApplicationNumberDefaults defaults) {
      this(defaults.getPrefix(), defaults.getSequenceDigits(), defaults.getVersion());
    }
  }

  public Settings current() {
    return new Settings(repository.findFirstByOrderByIdAsc());
  }

  @Transactional
  public Settings update(String prefix, int sequenceDigits, long version) {
    var defaults = repository.findFirstByOrderByIdAsc();
    defaults.configure(prefix, sequenceDigits, version);
    return new Settings(repository.saveAndFlush(defaults));
  }
}
