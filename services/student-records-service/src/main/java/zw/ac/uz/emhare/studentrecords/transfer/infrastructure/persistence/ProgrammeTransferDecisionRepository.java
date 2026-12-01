package zw.ac.uz.emhare.studentrecords.transfer.infrastructure.persistence;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import zw.ac.uz.emhare.studentrecords.transfer.domain.model.ProgrammeTransferDecision;
import zw.ac.uz.emhare.studentrecords.transfer.domain.model.ProgrammeTransferDecision.Stage;
import zw.ac.uz.emhare.studentrecords.transfer.domain.model.ProgrammeTransferDecision.Status;

/**
 * @author Tinashe K
 */
public interface ProgrammeTransferDecisionRepository
    extends JpaRepository<ProgrammeTransferDecision, UUID> {
  List<ProgrammeTransferDecision> findAllByTransferRequestIdAndDeletedAtIsNullOrderByStageOrderAsc(
      UUID transferRequestId);

  Optional<ProgrammeTransferDecision> findByTransferRequestIdAndDecisionStageAndDeletedAtIsNull(
      UUID transferRequestId, Stage stage);

  Optional<ProgrammeTransferDecision>
      findFirstByTransferRequestIdAndStatusAndDeletedAtIsNullOrderByStageOrderAsc(
          UUID transferRequestId, Status status);
}
