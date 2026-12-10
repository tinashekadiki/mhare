package zw.ac.uz.emhare.admissions.infrastructure.persistence;

import java.util.*;
import org.springframework.data.jpa.repository.JpaRepository;
import zw.ac.uz.emhare.admissions.domain.model.ApplicantSchoolAttendance;

/**
 * @author Tinashe K
 */
public interface ApplicantSchoolAttendanceRepository
    extends JpaRepository<ApplicantSchoolAttendance, UUID> {
  List<ApplicantSchoolAttendance> findAllByApplicationIdOrderByStartedOnAscSchoolNameAsc(
      UUID applicationId);

  Optional<ApplicantSchoolAttendance> findByIdAndApplicationId(UUID id, UUID applicationId);
}
