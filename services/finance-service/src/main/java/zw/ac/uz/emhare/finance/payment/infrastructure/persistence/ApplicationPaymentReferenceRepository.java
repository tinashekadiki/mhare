package zw.ac.uz.emhare.finance.payment.infrastructure.persistence;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import zw.ac.uz.emhare.finance.billing.domain.model.*;
import zw.ac.uz.emhare.finance.catalogue.domain.model.*;
import zw.ac.uz.emhare.finance.collections.domain.model.*;
import zw.ac.uz.emhare.finance.infrastructure.messaging.model.*;
import zw.ac.uz.emhare.finance.payment.*;
import zw.ac.uz.emhare.finance.payment.domain.model.*;
import zw.ac.uz.emhare.finance.payment.domain.model.ApplicationPaymentReference;
import zw.ac.uz.emhare.finance.payment.provider.infrastructure.persistence.model.*;
import zw.ac.uz.emhare.finance.student.domain.model.*;

public interface ApplicationPaymentReferenceRepository
    extends JpaRepository<ApplicationPaymentReference, UUID> {

  @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
  @org.springframework.data.jpa.repository.Query(
      "select r from ApplicationPaymentReference r where r.sourceApplicationId = :applicationId and r.deletedAt is null")
  Optional<ApplicationPaymentReference> lockByApplicationId(
      @org.springframework.data.repository.query.Param("applicationId") UUID applicationId);

  Optional<ApplicationPaymentReference> findByReferenceAndDeletedAtIsNull(String reference);

  Optional<ApplicationPaymentReference> findBySourceApplicationIdAndDeletedAtIsNull(
      UUID sourceApplicationId);

  List<ApplicationPaymentReference> findBySourceApplicationIdInAndDeletedAtIsNull(
      Collection<UUID> sourceApplicationIds);
}
