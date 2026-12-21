package zw.ac.uz.emhare.academicsetup.infrastructure.persistence;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import zw.ac.uz.emhare.academicsetup.domain.model.*;
import zw.ac.uz.emhare.academicsetup.domain.model.AcademicModule;

/**
 * @author Tinashe K
 */
public interface AcademicModuleRepository extends JpaRepository<AcademicModule, UUID> {
  List<AcademicModule> findAllByOrderByCodeAsc();

  boolean existsByCodeIgnoreCase(String code);

  boolean existsByCodeIgnoreCaseAndIdNot(String code, UUID id);

  boolean existsByOwningAcademicUnitId(UUID academicUnitId);

  boolean existsByOwningAcademicUnitAcademicUnitTypeId(UUID academicUnitTypeId);

  List<AcademicModule> findAllByOwningAcademicUnitIdInOrderById(List<UUID> unitIds);

  List<AcademicModule> findAllByDeletedAtIsNotNullOrderByCodeAsc();
}
