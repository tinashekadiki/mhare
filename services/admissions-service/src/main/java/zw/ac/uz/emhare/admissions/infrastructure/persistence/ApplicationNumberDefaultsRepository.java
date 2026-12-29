package zw.ac.uz.emhare.admissions.infrastructure.persistence;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import zw.ac.uz.emhare.admissions.domain.model.ApplicationNumberDefaults;

/**
 * @author Tinashe K
 */
public interface ApplicationNumberDefaultsRepository
    extends JpaRepository<ApplicationNumberDefaults, UUID> {
  ApplicationNumberDefaults findFirstByOrderByIdAsc();
}
