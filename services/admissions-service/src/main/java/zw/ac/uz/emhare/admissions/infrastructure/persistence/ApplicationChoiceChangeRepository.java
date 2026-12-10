package zw.ac.uz.emhare.admissions.infrastructure.persistence;

import java.util.*;
import org.springframework.data.jpa.repository.JpaRepository;
import zw.ac.uz.emhare.admissions.domain.model.ApplicationChoiceChange;

public interface ApplicationChoiceChangeRepository
    extends JpaRepository<ApplicationChoiceChange, UUID> {
  List<ApplicationChoiceChange> findAllByApplicationIdOrderByRequestedAtDesc(UUID applicationId);

  Optional<ApplicationChoiceChange> findByApplicationIdAndRequestId(
      UUID applicationId, UUID requestId);

  Optional<ApplicationChoiceChange> findByApplicationIdAndId(UUID applicationId, UUID id);

  boolean existsByApplicationIdAndOutcome(UUID applicationId, String outcome);
}
