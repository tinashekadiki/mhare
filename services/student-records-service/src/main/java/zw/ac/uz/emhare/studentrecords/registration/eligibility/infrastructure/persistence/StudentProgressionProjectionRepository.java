package zw.ac.uz.emhare.studentrecords.registration.eligibility.infrastructure.persistence;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import zw.ac.uz.emhare.studentrecords.registration.eligibility.domain.model.StudentProgressionProjection;

/**
 * @author Tinashe K
 */
public interface StudentProgressionProjectionRepository
    extends JpaRepository<StudentProgressionProjection, UUID> {
  Optional<StudentProgressionProjection> findBySourceDecisionIdAndDeletedAtIsNull(
      UUID sourceDecisionId);

  Optional<StudentProgressionProjection>
      findFirstByStudentIdAndProgrammeEnrolmentIdAndDeletedAtIsNullOrderByDecidedAtDesc(
          UUID studentId, UUID programmeEnrolmentId);
}
