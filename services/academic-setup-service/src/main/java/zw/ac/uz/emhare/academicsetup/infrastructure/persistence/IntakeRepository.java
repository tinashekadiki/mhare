package zw.ac.uz.emhare.academicsetup.infrastructure.persistence;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import zw.ac.uz.emhare.academicsetup.domain.model.*;
import zw.ac.uz.emhare.academicsetup.domain.model.CalendarStatus;
import zw.ac.uz.emhare.academicsetup.domain.model.Intake;

/**
 * @author Tinashe K
 */
public interface IntakeRepository extends JpaRepository<Intake, UUID> {
  @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
  @org.springframework.data.jpa.repository.Query("select i from Intake i where i.id=:id")
  java.util.Optional<Intake> lockForOfferDateChange(
      @org.springframework.data.repository.query.Param("id") UUID id);

  List<Intake> findAllByOrderByStartsOnDesc();

  boolean existsByCodeIgnoreCase(String code);

  boolean existsByCodeIgnoreCaseAndIdNot(String code, UUID id);

  boolean existsByAcademicYearIdAndStatus(UUID academicYearId, CalendarStatus status);

  List<Intake> findAllByAcademicYearId(UUID academicYearId);
}
