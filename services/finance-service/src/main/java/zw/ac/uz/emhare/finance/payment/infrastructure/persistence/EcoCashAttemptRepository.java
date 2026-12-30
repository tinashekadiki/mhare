package zw.ac.uz.emhare.finance.payment.infrastructure.persistence;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import zw.ac.uz.emhare.finance.payment.domain.model.EcoCashAttempt;

public interface EcoCashAttemptRepository extends JpaRepository<EcoCashAttempt, UUID> {
  java.util.List<EcoCashAttempt> findByStateInOrderByCreatedAtAscIdAsc(
      java.util.List<String> states, org.springframework.data.domain.Pageable page);

  java.util.List<EcoCashAttempt> findByPaymentReferenceIdAndStateIn(
      UUID paymentReferenceId, java.util.List<String> states);

  boolean existsByPaymentReferenceIdAndState(UUID paymentReferenceId, String state);

  @org.springframework.data.jpa.repository.Query(
      value =
          """
      select a.* from ecocash_payment_attempts a
      join application_payment_references r on r.id=a.payment_reference_id
      where a.deleted_at is null and a.state='PENDING' and a.created_at <= :cutoff
        and r.deleted_at is null and r.status='PENDING'
        and (r.expires_at is null or r.expires_at>current_timestamp)
      order by a.created_at limit 100 for update of r skip locked
      """,
      nativeQuery = true)
  java.util.List<EcoCashAttempt> lockExpiredPrompts(
      @org.springframework.data.repository.query.Param("cutoff") java.time.Instant cutoff);

  Optional<EcoCashAttempt> findByCorrelator(String correlator);

  Optional<EcoCashAttempt> findByPaymentReferenceIdAndRequestId(
      UUID paymentReferenceId, UUID requestId);

  Optional<EcoCashAttempt> findFirstByPaymentReferenceIdOrderByCreatedAtDescIdDesc(
      UUID paymentReferenceId);
}
