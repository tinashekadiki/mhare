package zw.ac.uz.emhare.admissions.infrastructure.persistence;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import zw.ac.uz.emhare.admissions.application.*;
import zw.ac.uz.emhare.admissions.domain.model.*;
import zw.ac.uz.emhare.admissions.domain.model.OfferDispatch;
import zw.ac.uz.emhare.admissions.infrastructure.messaging.model.*;

/**
 * @author Tinashe K
 */
public interface OfferDispatchRepository extends JpaRepository<OfferDispatch, UUID> {
  List<OfferDispatch> findAllByOfferIdAndDeletedAtIsNullOrderBySentAtDesc(UUID offerId);

  List<OfferDispatch>
      findAllByOfferPublicationIdAndDeliveryMethodCodeAndDeletedAtIsNullOrderByAttemptNumberDesc(
          UUID publicationId, String deliveryMethodCode);

  java.util.Optional<OfferDispatch> findByNotificationEventIdAndDeletedAtIsNull(
      UUID notificationEventId);
}
