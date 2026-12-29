package zw.ac.uz.emhare.finance.payment.infrastructure.persistence;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import zw.ac.uz.emhare.finance.payment.domain.model.ApplicationPaymentDefaults;

/**
 * @author Tinashe K
 */
public interface ApplicationPaymentDefaultsRepository
    extends JpaRepository<ApplicationPaymentDefaults, UUID> {
  ApplicationPaymentDefaults findFirstByOrderByIdAsc();
}
