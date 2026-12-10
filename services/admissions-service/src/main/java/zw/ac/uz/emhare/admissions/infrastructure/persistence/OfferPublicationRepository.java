package zw.ac.uz.emhare.admissions.infrastructure.persistence;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import zw.ac.uz.emhare.admissions.domain.model.OfferPublication;

/**
 * @author Tinashe K
 */
public interface OfferPublicationRepository extends JpaRepository<OfferPublication, UUID> {
  @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
  @org.springframework.data.jpa.repository.Query(
      "select p from OfferPublication p where p.id = :publicationId and p.offer.id = :offerId")
  Optional<OfferPublication> lockForDispatch(UUID offerId, UUID publicationId);

  Optional<OfferPublication> findByOfferIdAndCurrentPublicationTrueAndDeletedAtIsNull(UUID offerId);

  List<OfferPublication> findAllByOfferIdAndDeletedAtIsNullOrderByPublicationSequenceDesc(
      UUID offerId);

  Optional<OfferPublication> findByNotificationEventIdAndDeletedAtIsNull(UUID notificationEventId);

  int countByOfferIdAndDeletedAtIsNull(UUID offerId);
}
