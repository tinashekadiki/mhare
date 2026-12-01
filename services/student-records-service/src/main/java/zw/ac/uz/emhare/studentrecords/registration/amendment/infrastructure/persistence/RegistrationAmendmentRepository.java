package zw.ac.uz.emhare.studentrecords.registration.amendment.infrastructure.persistence;

import java.util.UUID;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.JpaRepository;
import zw.ac.uz.emhare.studentrecords.registration.amendment.domain.model.RegistrationAmendment;

/**
 * @author Tinashe K
 */
public interface RegistrationAmendmentRepository
    extends JpaRepository<RegistrationAmendment, UUID> {
  Page<RegistrationAmendment> findAllByDeletedAtIsNullOrderByRequestedAtDesc(Pageable pageable);

  long countByRegistrationSessionIdAndDeletedAtIsNull(UUID registrationSessionId);

  boolean existsByRegistrationSessionIdAndStatusAndDeletedAtIsNull(
      UUID registrationSessionId, RegistrationAmendment.Status status);
}
