package zw.ac.uz.emhare.studentrecords.transfer.infrastructure.persistence;

import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import zw.ac.uz.emhare.studentrecords.transfer.domain.model.ProgrammeTransferRequest;

/**
 * @author Tinashe K
 */
public interface ProgrammeTransferRequestRepository
    extends JpaRepository<ProgrammeTransferRequest, UUID> {
  Page<ProgrammeTransferRequest> findAllByDeletedAtIsNull(Pageable pageable);

  boolean existsBySourceEnrolmentIdAndStatusInAndDeletedAtIsNull(
      UUID sourceEnrolmentId, java.util.Collection<ProgrammeTransferRequest.Status> statuses);
}
