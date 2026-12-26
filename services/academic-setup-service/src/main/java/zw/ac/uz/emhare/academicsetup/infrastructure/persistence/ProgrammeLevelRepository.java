package zw.ac.uz.emhare.academicsetup.infrastructure.persistence;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import zw.ac.uz.emhare.academicsetup.domain.model.*;
import zw.ac.uz.emhare.academicsetup.domain.model.ProgrammeLevel;

/**
 * @author Tinashe K
 */
public interface ProgrammeLevelRepository extends JpaRepository<ProgrammeLevel, UUID> {
  List<ProgrammeLevel> findAllByOrderBySortOrderAsc();

  boolean existsByCodeIgnoreCase(String code);

  boolean existsByCodeIgnoreCaseAndIdNot(String code, UUID id);

  boolean existsBySortOrder(int sortOrder);

  boolean existsBySortOrderAndIdNot(int sortOrder, UUID id);
}
