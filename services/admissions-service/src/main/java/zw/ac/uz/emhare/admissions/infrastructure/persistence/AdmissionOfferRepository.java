package zw.ac.uz.emhare.admissions.infrastructure.persistence;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import zw.ac.uz.emhare.admissions.application.*;
import zw.ac.uz.emhare.admissions.domain.model.*;
import zw.ac.uz.emhare.admissions.domain.model.AdmissionOffer;
import zw.ac.uz.emhare.admissions.infrastructure.messaging.model.*;

/**
 * @author Tinashe K
 */
public interface AdmissionOfferRepository extends JpaRepository<AdmissionOffer, UUID> {
  @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
  @org.springframework.data.jpa.repository.Query(
      "select o from AdmissionOffer o where o.application.id = :applicationId and o.deletedAt is null order by o.id")
  List<AdmissionOffer> lockForApplicationWithdrawal(
      @org.springframework.data.repository.query.Param("applicationId") UUID applicationId);

  List<AdmissionOffer> findAllByDeletedAtIsNullOrderByCreatedAtDesc();

  List<AdmissionOffer> findAllByApplicationIdAndDeletedAtIsNullOrderByCreatedAtDesc(
      UUID applicationId);

  List<AdmissionOffer> findAllByApplicationApplicantUserIdAndDeletedAtIsNullOrderByCreatedAtDesc(
      UUID userId);

  List<AdmissionOffer> findAllByOfferBatchIdAndDeletedAtIsNull(UUID offerBatchId);

  Optional<AdmissionOffer> findByIdAndApplicationApplicantUserIdAndDeletedAtIsNull(
      UUID id, UUID userId);

  Optional<AdmissionOffer> findByProgrammeChoiceIdAndDeletedAtIsNull(UUID programmeChoiceId);
}
