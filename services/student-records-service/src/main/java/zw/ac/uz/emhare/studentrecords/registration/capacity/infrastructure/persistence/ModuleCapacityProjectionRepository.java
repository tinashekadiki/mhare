package zw.ac.uz.emhare.studentrecords.registration.capacity.infrastructure.persistence;

import jakarta.persistence.LockModeType;
import java.util.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import zw.ac.uz.emhare.studentrecords.registration.capacity.domain.model.ModuleCapacityProjection;

/**
 * @author Tinashe K
 */
public interface ModuleCapacityProjectionRepository
    extends JpaRepository<ModuleCapacityProjection, UUID> {
  Optional<ModuleCapacityProjection> findByAcademicPeriodIdAndCurriculumModuleIdAndDeletedAtIsNull(
      UUID academicPeriodId, UUID curriculumModuleId);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query(
      "select p from ModuleCapacityProjection p where p.academicPeriodId=:periodId and p.curriculumModuleId=:curriculumId and p.deletedAt is null")
  Optional<ModuleCapacityProjection> lockForAllocation(
      @Param("periodId") UUID periodId, @Param("curriculumId") UUID curriculumId);
}
