package zw.ac.uz.emhare.studentrecords.conversion.infrastructure.persistence;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import zw.ac.uz.emhare.studentrecords.conversion.*;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.*;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentProfile;
import zw.ac.uz.emhare.studentrecords.infrastructure.messaging.model.*;
import zw.ac.uz.emhare.studentrecords.registration.domain.model.*;

/**
 * @author Tinashe K
 */
public interface StudentProfileRepository extends JpaRepository<StudentProfile, UUID> {
  @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
  @org.springframework.data.jpa.repository.Query(
      "select s from StudentProfile s where s.studentNumber=:number and s.deletedAt is null")
  Optional<StudentProfile> lockByStudentNumber(
      @org.springframework.data.repository.query.Param("number") String number);

  Optional<StudentProfile> findBySourceOfferIdAndDeletedAtIsNull(UUID sourceOfferId);

  Optional<StudentProfile> findByIdAndDeletedAtIsNull(UUID id);

  Optional<StudentProfile> findByUserIdAndDeletedAtIsNull(UUID userId);

  Page<StudentProfile> findAllByDeletedAtIsNullOrderByStudentNumberAsc(Pageable pageable);
}
