package zw.ac.uz.emhare.finance.payment.provider.infrastructure.persistence;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import zw.ac.uz.emhare.finance.billing.domain.model.*;
import zw.ac.uz.emhare.finance.catalogue.domain.model.*;
import zw.ac.uz.emhare.finance.collections.domain.model.*;
import zw.ac.uz.emhare.finance.infrastructure.messaging.model.*;
import zw.ac.uz.emhare.finance.payment.domain.model.*;
import zw.ac.uz.emhare.finance.payment.provider.*;
import zw.ac.uz.emhare.finance.payment.provider.infrastructure.persistence.model.*;
import zw.ac.uz.emhare.finance.payment.provider.infrastructure.persistence.model.ApplicationPaymentProviderAttempt;
import zw.ac.uz.emhare.finance.student.domain.model.*;

/**
 * @author Tinashe K
 */
public interface ApplicationPaymentProviderAttemptRepository
    extends JpaRepository<ApplicationPaymentProviderAttempt, UUID> {
  Optional<ApplicationPaymentProviderAttempt>
      findBySourceApplicationIdAndProviderCodeAndCheckoutIdAndDeletedAtIsNull(
          UUID applicationId, String provider, String checkoutId);

  Optional<ApplicationPaymentProviderAttempt> findByIdAndDeletedAtIsNull(UUID id);

  Optional<ApplicationPaymentProviderAttempt>
      findFirstBySourceApplicationIdAndProviderCodeAndDeletedAtIsNullOrderByCreatedAtDesc(
          UUID sourceApplicationId, String provider);
}
