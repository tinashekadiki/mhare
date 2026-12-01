package zw.ac.uz.emhare.admissions.infrastructure.persistence;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import zw.ac.uz.emhare.admissions.domain.model.ProgrammeReassignmentEvent;

/**
 * @author Tinashe K
 */
public interface ProgrammeReassignmentEventRepository
    extends JpaRepository<ProgrammeReassignmentEvent, UUID> {
  List<ProgrammeReassignmentEvent> findAllByApplicationIdOrderByRoutedAtAsc(UUID applicationId);
}
