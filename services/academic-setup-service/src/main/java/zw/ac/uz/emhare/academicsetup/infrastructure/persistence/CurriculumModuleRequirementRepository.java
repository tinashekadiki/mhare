package zw.ac.uz.emhare.academicsetup.infrastructure.persistence;

import java.util.*;
import org.springframework.data.jpa.repository.JpaRepository;
import zw.ac.uz.emhare.academicsetup.domain.model.CurriculumModuleRequirement;

/**
 * @author Tinashe K
 */
public interface CurriculumModuleRequirementRepository
    extends JpaRepository<CurriculumModuleRequirement, UUID> {
  List<CurriculumModuleRequirement> findAllByCurriculumModuleIdAndStatusAndDeletedAtIsNull(
      UUID moduleId, CurriculumModuleRequirement.Status status);

  List<CurriculumModuleRequirement>
      findAllByCurriculumModuleProgrammeVersionIdAndDeletedAtIsNullOrderByCurriculumModuleSortOrderAsc(
          UUID programmeVersionId);

  Optional<CurriculumModuleRequirement> findByIdAndDeletedAtIsNull(UUID id);
}
