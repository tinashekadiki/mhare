package zw.ac.uz.emhare.academicsetup.infrastructure.persistence;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import zw.ac.uz.emhare.academicsetup.domain.model.AcademicYear;

/**
 * @author Tinashe K
 */
public interface AcademicYearRepository extends JpaRepository<AcademicYear, UUID> {
  List<AcademicYear> findAllByOrderByStartDateDesc();

  boolean existsByNameIgnoreCase(String name);

  boolean existsByNameIgnoreCaseAndIdNot(String name, UUID id);
}
