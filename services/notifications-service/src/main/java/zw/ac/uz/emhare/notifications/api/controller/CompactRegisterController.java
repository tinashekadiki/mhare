package zw.ac.uz.emhare.notifications.api.controller;

import static zw.ac.uz.emhare.common.persistence.CompactRecord.field;

import jakarta.persistence.EntityManager;
import java.util.Map;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import zw.ac.uz.emhare.common.persistence.CompactRecord;
import zw.ac.uz.emhare.common.security.permission.DeclaresPermissions;
import zw.ac.uz.emhare.notifications.domain.model.InAppNotification;
import zw.ac.uz.emhare.notifications.domain.model.NotificationConsent;
import zw.ac.uz.emhare.notifications.domain.model.NotificationDeliveryAttempt;
import zw.ac.uz.emhare.notifications.domain.model.NotificationEventInbox;
import zw.ac.uz.emhare.notifications.domain.model.NotificationProviderCallback;
import zw.ac.uz.emhare.notifications.domain.model.NotificationRequest;
import zw.ac.uz.emhare.notifications.domain.model.NotificationTemplate;

/** Details and recorded revisions for the service's administrative registers. @author Tinashe K */
@RestController
@Transactional(readOnly = true)
@RequestMapping("/api/notifications/compact-records")
public class CompactRegisterController {
  private static final Map<String, CompactRecord> RECORDS =
      Map.ofEntries(
          Map.entry(
              "notification-requests",
              CompactRecord.of(
                  NotificationRequest.class,
                  "Notification request",
                  field("Template code", NotificationRequest::getTemplateCode),
                  field("Status", NotificationRequest::getStatus),
                  field("Channel", NotificationRequest::getChannel),
                  field("Subject", NotificationRequest::getSubject),
                  field("Scheduled at", NotificationRequest::getScheduledAt),
                  field("Sent at", NotificationRequest::getSentAt),
                  field("Request number", NotificationRequest::getRequestNumber),
                  field("Source service", NotificationRequest::getSourceService),
                  field("Event type", NotificationRequest::getEventType),
                  field("Template version", NotificationRequest::getTemplateVersion))),
          Map.entry(
              "notification-event-inbox",
              CompactRecord.of(
                  NotificationEventInbox.class,
                  "Notification inbox event",
                  field("Status", NotificationEventInbox::getStatus),
                  field("Source service", NotificationEventInbox::getSourceService),
                  field("Event type", NotificationEventInbox::getEventType),
                  field("Received at", NotificationEventInbox::getReceivedAt),
                  field("Processed at", NotificationEventInbox::getProcessedAt),
                  field("Attempt count", NotificationEventInbox::getAttemptCount),
                  field("Max attempts", NotificationEventInbox::getMaxAttempts),
                  field("Next attempt at", NotificationEventInbox::getNextAttemptAt),
                  field("Last attempt at", NotificationEventInbox::getLastAttemptAt),
                  field("Manual retry at", NotificationEventInbox::getManualRetryAt))),
          Map.entry(
              "notification-templates",
              CompactRecord.of(
                  NotificationTemplate.class,
                  "Notification template",
                  field("Name", NotificationTemplate::getName),
                  field("Code", NotificationTemplate::getCode),
                  field("Status", NotificationTemplate::getStatus),
                  field("Template version", NotificationTemplate::getTemplateVersion),
                  field("Event type", NotificationTemplate::getEventType),
                  field("Channel", NotificationTemplate::getChannel),
                  field("Category", NotificationTemplate::getCategory),
                  field("Locale", NotificationTemplate::getLocale),
                  field("Subject template", NotificationTemplate::getSubjectTemplate),
                  field("Approved at", NotificationTemplate::getApprovedAt))),
          Map.entry(
              "notification-consents",
              CompactRecord.of(
                  NotificationConsent.class,
                  "Notification consent",
                  field("Status", NotificationConsent::getStatus),
                  field("Channel", NotificationConsent::getChannel),
                  field("Category", NotificationConsent::getCategory),
                  field("Source", NotificationConsent::getSource),
                  field("Evidence reference", NotificationConsent::getEvidenceReference),
                  field("Effective from", NotificationConsent::getEffectiveFrom),
                  field("Effective until", NotificationConsent::getEffectiveUntil))),
          Map.entry(
              "notification-delivery-attempts",
              CompactRecord.of(
                  NotificationDeliveryAttempt.class,
                  "Delivery attempt",
                  field("Attempt number", NotificationDeliveryAttempt::getAttemptNumber),
                  field("Provider code", NotificationDeliveryAttempt::getProviderCode),
                  field("Started at", NotificationDeliveryAttempt::getStartedAt),
                  field("Completed at", NotificationDeliveryAttempt::getCompletedAt),
                  field("Outcome", NotificationDeliveryAttempt::getOutcome),
                  field("Error code", NotificationDeliveryAttempt::getErrorCode))),
          Map.entry(
              "notification-provider-callbacks",
              CompactRecord.of(
                  NotificationProviderCallback.class,
                  "Provider callback",
                  field("Provider code", NotificationProviderCallback::getProviderCode),
                  field("Received at", NotificationProviderCallback::getReceivedAt),
                  field("Provider event ID", NotificationProviderCallback::getProviderEventId),
                  field("Delivery status", NotificationProviderCallback::getDeliveryStatus),
                  field("Occurred at", NotificationProviderCallback::getOccurredAt),
                  field("Error code", NotificationProviderCallback::getErrorCode))),
          Map.entry(
              "in-app-notifications",
              CompactRecord.of(
                  InAppNotification.class,
                  "In-app notification",
                  field("Title", InAppNotification::getTitle),
                  field("Read at", InAppNotification::getReadAt),
                  field("Delivered at", InAppNotification::getDeliveredAt))));

  private final EntityManager entityManager;

  public CompactRegisterController(EntityManager entityManager) {
    this.entityManager = entityManager;
  }

  @PreAuthorize("hasAnyAuthority('PERM_NOTIFICATIONS_NOTIFICATION_READ')")
  @DeclaresPermissions(
      existingOnly = true,
      value = {"NOTIFICATIONS_NOTIFICATION_READ"})
  @GetMapping(
      "/{kind:notification-requests|notification-event-inbox|notification-templates|notification-consents|notification-delivery-attempts|notification-provider-callbacks|in-app-notifications}/{id}")
  public CompactRecord.Result readNotificationRequests(
      @PathVariable String kind,
      @PathVariable UUID id,
      @RequestParam(defaultValue = "false") boolean audit) {
    return RECORDS.get(kind).read(entityManager, id, audit);
  }
}
