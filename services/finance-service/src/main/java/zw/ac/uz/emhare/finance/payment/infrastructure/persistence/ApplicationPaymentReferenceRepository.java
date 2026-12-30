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
      "select r from ApplicationPaymentReference r where r.sourceApplicationId = :applicationId and"
          + " r.deletedAt is null")
  Optional<ApplicationPaymentReference> lockByApplicationId(
      @org.springframework.data.repository.query.Param("applicationId") UUID applicationId);

  @org.springframework.data.jpa.repository.Query(
      value =
          """
SELECT r.* FROM application_payment_references r
WHERE r.deleted_at IS NULL AND r.id IN (
  SELECT payment_reference_id FROM ecocash_payment_attempts WHERE reference_code=:reference AND deleted_at IS NULL
  UNION ALL
  SELECT payment_reference_id FROM application_payment_provider_attempts WHERE merchant_reference=:reference AND deleted_at IS NULL
)
""",
      nativeQuery = true)
  Optional<ApplicationPaymentReference> findByAttemptReference(
      @org.springframework.data.repository.query.Param("reference") String reference);

  Optional<ApplicationPaymentReference> findByReferenceAndDeletedAtIsNull(String reference);

  Optional<ApplicationPaymentReference> findBySourceApplicationIdAndDeletedAtIsNull(
      UUID sourceApplicationId);

  // Lock the fee first, as in settlement, and let concurrent workers skip active payments.
  @org.springframework.data.jpa.repository.Query(
      value =
          """
      select r.* from application_payment_references r
      where r.deleted_at is null and exists (select 1 from ecocash_payment_attempts a
          where a.payment_reference_id=r.id and a.deleted_at is null and a.state in ('PENDING','TIMEOUT'))
        and (r.status in ('EXPIRED','CANCELLED')
          or (r.status='PENDING' and r.expires_at <= current_timestamp)
          or (r.status='PAID' and exists (
            select 1 from application_payments p where p.payment_reference_id=r.id
              and p.status='CONFIRMED' and p.provider_code <> 'ECOCASH' and p.deleted_at is null)))
      order by r.created_at,r.id limit 100 for update of r skip locked
      """,
      nativeQuery = true)
  List<ApplicationPaymentReference> lockClosedFeesWithPendingWalletAttempts();

  List<ApplicationPaymentReference> findBySourceApplicationIdInAndDeletedAtIsNull(
      Collection<UUID> sourceApplicationIds);
}
