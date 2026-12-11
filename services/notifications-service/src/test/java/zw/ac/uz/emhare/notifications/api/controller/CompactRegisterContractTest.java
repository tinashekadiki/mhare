package zw.ac.uz.emhare.notifications.api.controller;

import static org.mockito.Mockito.mock;

import jakarta.persistence.EntityManager;
import java.util.Map;
import org.junit.jupiter.api.Test;
import zw.ac.uz.emhare.notifications.domain.model.InAppNotification;
import zw.ac.uz.emhare.notifications.domain.model.NotificationConsent;
import zw.ac.uz.emhare.notifications.domain.model.NotificationDeliveryAttempt;
import zw.ac.uz.emhare.notifications.domain.model.NotificationEventInbox;
import zw.ac.uz.emhare.notifications.domain.model.NotificationProviderCallback;
import zw.ac.uz.emhare.notifications.domain.model.NotificationRequest;
import zw.ac.uz.emhare.notifications.domain.model.NotificationTemplate;
import zw.ac.uz.emhare.testsupport.registers.CompactRegisterContract;

/**
 * @author Tinashe K
 */
class CompactRegisterContractTest {
  @Test
  void routesKnownRegisterRecordsToTheirServiceProjection() throws Exception {
    EntityManager manager = mock(EntityManager.class);
    CompactRegisterContract.verify(
        new CompactRegisterController(manager),
        manager,
        "/api/notifications/compact-records",
        Map.ofEntries(
            Map.entry("notification-requests", NotificationRequest.class),
            Map.entry("notification-event-inbox", NotificationEventInbox.class),
            Map.entry("notification-templates", NotificationTemplate.class),
            Map.entry("notification-consents", NotificationConsent.class),
            Map.entry("notification-delivery-attempts", NotificationDeliveryAttempt.class),
            Map.entry("notification-provider-callbacks", NotificationProviderCallback.class),
            Map.entry("in-app-notifications", InAppNotification.class)));
  }
}
