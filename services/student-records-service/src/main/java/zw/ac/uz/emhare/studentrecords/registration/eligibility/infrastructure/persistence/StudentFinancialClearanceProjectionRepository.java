package zw.ac.uz.emhare.studentrecords.registration.eligibility.infrastructure.persistence;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import zw.ac.uz.emhare.studentrecords.registration.eligibility.domain.model.StudentFinancialClearanceProjection;

/**
 * @author Tinashe K
 */
public interface StudentFinancialClearanceProjectionRepository
    extends JpaRepository<StudentFinancialClearanceProjection, UUID> {
  Optional<StudentFinancialClearanceProjection> findBySourceClearanceIdAndDeletedAtIsNull(
      UUID sourceClearanceId);

  Optional<StudentFinancialClearanceProjection>
      findFirstByStudentIdAndProgrammeEnrolmentIdAndAcademicPeriodIdAndDeletedAtIsNullOrderByCheckedAtDesc(
          UUID studentId, UUID programmeEnrolmentId, UUID academicPeriodId);

  Optional<StudentFinancialClearanceProjection>
      findByStudentIdAndProgrammeEnrolmentIdAndAcademicPeriodIdAndRequestEventIdAndDeletedAtIsNull(
          UUID studentId, UUID programmeEnrolmentId, UUID academicPeriodId, UUID requestEventId);
}
