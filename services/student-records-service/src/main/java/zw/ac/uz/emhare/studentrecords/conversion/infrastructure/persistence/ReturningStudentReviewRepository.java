package zw.ac.uz.emhare.studentrecords.conversion.infrastructure.persistence;

import jakarta.persistence.LockModeType;
import java.util.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.ReturningStudentReview;

public interface ReturningStudentReviewRepository
    extends JpaRepository<ReturningStudentReview, UUID> {
  boolean existsByOfferId(UUID offerId);

  List<ReturningStudentReview> findAllByVerifiedAtIsNullOrderByCreatedAtAsc();

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select r from ReturningStudentReview r where r.id=:id")
  Optional<ReturningStudentReview> lockById(@Param("id") UUID id);
}
