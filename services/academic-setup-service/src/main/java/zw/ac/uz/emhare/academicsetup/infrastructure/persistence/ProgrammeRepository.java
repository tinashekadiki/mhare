package zw.ac.uz.emhare.academicsetup.infrastructure.persistence;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import zw.ac.uz.emhare.academicsetup.domain.model.*;
import zw.ac.uz.emhare.academicsetup.domain.model.Programme;

/**
 * @author Tinashe K
 */
public interface ProgrammeRepository extends JpaRepository<Programme, UUID> {
  @org.springframework.data.jpa.repository.Query(
      """
        select p from Programme p join fetch p.programmeLevel l
        where p.status = ACTIVE and l.id in :levels order by p.code, p.id
        """)
  List<Programme> findActiveInLevels(java.util.Set<UUID> levels);

  boolean existsByCodeIgnoreCase(String code);

  boolean existsByCodeIgnoreCaseAndIdNot(String code, UUID id);

  boolean existsByOwningAcademicUnitId(UUID academicUnitId);

  boolean existsByOwningAcademicUnitAcademicUnitTypeId(UUID academicUnitTypeId);

  List<Programme> findAllByOwningAcademicUnitIdInOrderById(List<UUID> unitIds);

  List<Programme> findAllByDeletedAtIsNotNullOrderByCodeAsc();
}
