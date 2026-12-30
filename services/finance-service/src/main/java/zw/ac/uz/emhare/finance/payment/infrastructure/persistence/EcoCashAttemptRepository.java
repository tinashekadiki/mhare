package zw.ac.uz.emhare.finance.payment.infrastructure.persistence;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import zw.ac.uz.emhare.finance.payment.domain.model.EcoCashAttempt;

public interface EcoCashAttemptRepository extends JpaRepository<EcoCashAttempt, UUID> {
  java.util.List<EcoCashAttempt> findByStateInOrderByCreatedAtAscIdAsc(
      java.util.List<String> states, org.springframework.data.domain.Pageable page);

  Optional<EcoCashAttempt> findByPaymentReferenceIdAndState(UUID paymentReferenceId, String state);

  Optional<EcoCashAttempt> findByCorrelator(String correlator);

  Optional<EcoCashAttempt> findByPaymentReferenceIdAndRequestId(
      UUID paymentReferenceId, UUID requestId);

  Optional<EcoCashAttempt> findFirstByPaymentReferenceIdOrderByCreatedAtDescIdDesc(
      UUID paymentReferenceId);
}
