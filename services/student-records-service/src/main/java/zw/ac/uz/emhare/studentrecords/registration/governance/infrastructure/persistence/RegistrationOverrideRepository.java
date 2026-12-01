package zw.ac.uz.emhare.studentrecords.registration.governance.infrastructure.persistence;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import zw.ac.uz.emhare.studentrecords.registration.governance.domain.model.RegistrationOverride;
import zw.ac.uz.emhare.studentrecords.registration.governance.domain.model.RegistrationOverrideStatus;

/**
 * @author Tinashe K
 */
public interface RegistrationOverrideRepository extends JpaRepository<RegistrationOverride, UUID> {
  Optional<RegistrationOverride> findByIdAndDeletedAtIsNull(UUID id);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select override from RegistrationOverride override where override.id = :id")
  Optional<RegistrationOverride> findByIdForUpdate(@Param("id") UUID id);

  List<RegistrationOverride>
      findAllByStudentIdAndProgrammeEnrolmentIdAndAcademicPeriodIdAndRuleCodeIgnoreCaseAndStatusAndDeletedAtIsNullOrderByRequestedAtDesc(
          UUID studentId,
          UUID programmeEnrolmentId,
          UUID academicPeriodId,
          String ruleCode,
          RegistrationOverrideStatus status);

  Page<RegistrationOverride> findAllByDeletedAtIsNullOrderByRequestedAtDesc(Pageable pageable);
}
