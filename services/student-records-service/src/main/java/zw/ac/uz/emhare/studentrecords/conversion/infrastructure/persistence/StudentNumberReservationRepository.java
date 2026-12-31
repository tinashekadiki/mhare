package zw.ac.uz.emhare.studentrecords.conversion.infrastructure.persistence;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentNumberReservation;

/**
 * @author Tinashe K
 */
public interface StudentNumberReservationRepository
    extends JpaRepository<StudentNumberReservation, UUID> {
  // Serialise the first allocation even when no row exists yet.
  @Query(
      value = "select 1 from pg_advisory_xact_lock(hashtextextended(cast(:userId as text), 0))",
      nativeQuery = true)
  int lockApplicant(@Param("userId") UUID userId);

  Optional<StudentNumberReservation> findByUserId(UUID userId);
}
