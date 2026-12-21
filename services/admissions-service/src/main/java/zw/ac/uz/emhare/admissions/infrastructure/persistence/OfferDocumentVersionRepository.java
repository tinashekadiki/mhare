package zw.ac.uz.emhare.admissions.infrastructure.persistence;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import zw.ac.uz.emhare.admissions.domain.model.OfferDocumentVersion;
import zw.ac.uz.emhare.admissions.domain.model.OfferDocumentVersionStatus;

/**
 * @author Tinashe K
 */
public interface OfferDocumentVersionRepository extends JpaRepository<OfferDocumentVersion, UUID> {
  Optional<OfferDocumentVersion> findFirstByOfferIdAndDeletedAtIsNullOrderByDocumentVersionDesc(
      UUID offerId);

  Optional<OfferDocumentVersion> findByIdAndOfferIdAndOfferApplicationIdAndDeletedAtIsNull(
      UUID id, UUID offerId, UUID applicationId);

  Page<OfferDocumentVersion>
      findByOfferIdAndOfferApplicationIdAndDeletedAtIsNullOrderByDocumentVersionDesc(
          UUID offerId, UUID applicationId, Pageable pageable);

  Optional<OfferDocumentVersion> findByOfferIdAndDocumentVersionAndDeletedAtIsNull(
      UUID offerId, int documentVersion);

  Optional<OfferDocumentVersion>
      findFirstByOfferIdAndStatusAndDeletedAtIsNullOrderByDocumentVersionDesc(
          UUID offerId, OfferDocumentVersionStatus status);

  int countByOfferIdAndDeletedAtIsNull(UUID offerId);
}
