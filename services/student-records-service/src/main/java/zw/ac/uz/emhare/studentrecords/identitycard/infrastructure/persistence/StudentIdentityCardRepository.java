package zw.ac.uz.emhare.studentrecords.identitycard.infrastructure.persistence;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import zw.ac.uz.emhare.studentrecords.identitycard.domain.model.StudentIdentityCard;
import zw.ac.uz.emhare.studentrecords.identitycard.domain.model.StudentIdentityCardStatus;

/**
 * @author Tinashe K
 */
public interface StudentIdentityCardRepository extends JpaRepository<StudentIdentityCard, UUID> {
  List<StudentIdentityCard> findAllByDeletedAtIsNullOrderByRequestedAtDesc();

  List<StudentIdentityCard> findAllByStudentIdAndDeletedAtIsNullOrderByCardVersionDesc(
      UUID studentId);

  Optional<StudentIdentityCard> findTopByStudentIdAndDeletedAtIsNullOrderByCardVersionDesc(
      UUID studentId);

  Optional<StudentIdentityCard> findByIdAndDeletedAtIsNull(UUID id);

  boolean existsByStudentIdAndStatusInAndDeletedAtIsNull(
      UUID studentId, List<StudentIdentityCardStatus> statuses);

  List<StudentIdentityCard> findAllByStatusAndExpiryDateBeforeAndDeletedAtIsNull(
      StudentIdentityCardStatus status, java.time.LocalDate expiryDate);
}
