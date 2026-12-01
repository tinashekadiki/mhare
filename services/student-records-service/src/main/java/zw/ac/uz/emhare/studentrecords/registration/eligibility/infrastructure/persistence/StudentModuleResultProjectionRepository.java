package zw.ac.uz.emhare.studentrecords.registration.eligibility.infrastructure.persistence;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import zw.ac.uz.emhare.studentrecords.registration.eligibility.domain.model.StudentModuleResultProjection;

/**
 * @author Tinashe K
 */
public interface StudentModuleResultProjectionRepository
    extends JpaRepository<StudentModuleResultProjection, UUID> {
  Optional<StudentModuleResultProjection> findBySourceResultIdAndDeletedAtIsNull(
      UUID sourceResultId);

  List<StudentModuleResultProjection>
      findAllByStudentIdAndModuleIdAndPassedTrueAndSupersededBySourceResultIdIsNullAndDeletedAtIsNullOrderByPublishedAtDesc(
          UUID studentId, UUID moduleId);
}
