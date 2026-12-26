package zw.ac.uz.emhare.academicsetup.infrastructure.persistence;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import zw.ac.uz.emhare.academicsetup.domain.model.*;
import zw.ac.uz.emhare.academicsetup.domain.model.ProgrammeType;

/**
 * @author Tinashe K
 */
public interface ProgrammeTypeRepository extends JpaRepository<ProgrammeType, UUID> {
  List<ProgrammeType> findAllByOrderByNameAsc();

  boolean existsByCodeIgnoreCase(String code);

  boolean existsByCodeIgnoreCaseAndIdNot(String code, UUID id);
}
