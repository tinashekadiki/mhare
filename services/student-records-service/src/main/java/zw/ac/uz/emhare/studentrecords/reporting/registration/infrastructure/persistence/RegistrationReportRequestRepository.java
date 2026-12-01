package zw.ac.uz.emhare.studentrecords.reporting.registration.infrastructure.persistence;

import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import zw.ac.uz.emhare.studentrecords.reporting.registration.domain.model.RegistrationReportRequest;

/**
 * @author Tinashe K
 */
public interface RegistrationReportRequestRepository
    extends JpaRepository<RegistrationReportRequest, UUID> {
  Page<RegistrationReportRequest> findAllByDeletedAtIsNullOrderByRequestedAtDesc(Pageable pageable);
}
