package zw.ac.uz.emhare.admissions.infrastructure.persistence;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import zw.ac.uz.emhare.admissions.application.*;
import zw.ac.uz.emhare.admissions.domain.model.*;
import zw.ac.uz.emhare.admissions.domain.model.AcademicReview;
import zw.ac.uz.emhare.admissions.infrastructure.messaging.model.*;

/**
 * @author Tinashe K
 */
public interface AcademicReviewRepository
    extends JpaRepository<AcademicReview, UUID>, JpaSpecificationExecutor<AcademicReview> {
  Optional<AcademicReview> findByApplicationIdAndProgrammeChoiceIdAndDeletedAtIsNull(
      UUID applicationId, UUID programmeChoiceId);

  java.util.List<AcademicReview> findAllByRecommendationAcademicUnitIdAndStatusAndDeletedAtIsNull(
      UUID recommendationAcademicUnitId, AcademicReviewStatus status);

  java.util.List<AcademicReview> findAllByApplicationIdAndDeletedAtIsNullOrderByCreatedAtDesc(
      UUID applicationId);

  Optional<AcademicReview> findFirstByApplicationIdAndDeletedAtIsNullOrderByCreatedAtDesc(
      UUID applicationId);
}
