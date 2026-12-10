package zw.ac.uz.emhare.admissions.infrastructure.persistence;

import java.util.*;
import org.springframework.data.jpa.repository.JpaRepository;
import zw.ac.uz.emhare.admissions.domain.model.ApplicationIntakeMovement;

/**
 * @author Tinashe K
 */
public interface ApplicationIntakeMovementRepository
    extends JpaRepository<ApplicationIntakeMovement, UUID> {
  Optional<ApplicationIntakeMovement> findByApplicationIdAndRequestId(
      UUID applicationId, UUID requestId);
}
