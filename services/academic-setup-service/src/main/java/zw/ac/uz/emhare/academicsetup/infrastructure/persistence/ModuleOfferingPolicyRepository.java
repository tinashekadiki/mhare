package zw.ac.uz.emhare.academicsetup.infrastructure.persistence;

import java.util.*;
import org.springframework.data.jpa.repository.JpaRepository;
import zw.ac.uz.emhare.academicsetup.domain.model.ModuleOfferingPolicy;

/**
 * @author Tinashe K
 */
public interface ModuleOfferingPolicyRepository extends JpaRepository<ModuleOfferingPolicy, UUID> {
  Optional<ModuleOfferingPolicy>
      findByAcademicPeriodIdAndCurriculumModuleIdAndStatusAndDeletedAtIsNull(
          UUID periodId, UUID moduleId, ModuleOfferingPolicy.Status status);

  Optional<ModuleOfferingPolicy> findByIdAndDeletedAtIsNull(UUID id);

  List<ModuleOfferingPolicy>
      findAllByAcademicPeriodIdAndCurriculumModuleProgrammeVersionIdAndDeletedAtIsNullOrderByCurriculumModuleSortOrderAsc(
          UUID academicPeriodId, UUID programmeVersionId);
}
