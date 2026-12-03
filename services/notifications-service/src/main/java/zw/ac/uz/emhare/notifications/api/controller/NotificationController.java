package zw.ac.uz.emhare.notifications.api.controller;

import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import zw.ac.uz.emhare.common.security.EmhareCurrentUserResolver;
import zw.ac.uz.emhare.common.security.permission.PermissionGroup;
import zw.ac.uz.emhare.common.security.permission.PermissionRisk;
import zw.ac.uz.emhare.common.security.permission.RequiresPermission;
import zw.ac.uz.emhare.notifications.*;
import zw.ac.uz.emhare.notifications.api.model.*;
import zw.ac.uz.emhare.notifications.api.model.NotificationApiModels.*;

/**
 * @author Tinashe K
 */
@RestController
@PermissionGroup(code = "NOTIFICATIONS_DELIVERY", name = "Notification delivery")
@RequestMapping("/api/notifications")
public class NotificationController {
  private final NotificationService service;
  private final EmhareCurrentUserResolver users;

  public NotificationController(NotificationService service, EmhareCurrentUserResolver users) {
    this.service = service;
    this.users = users;
  }

  @RequiresPermission(value = "NOTIFICATIONS_NOTIFICATION_READ", name = "View notification")
  @GetMapping
  public Register register() {
    return service.register();
  }

  @RequiresPermission(
      value = "NOTIFICATIONS_TEMPLATE_CREATE",
      name = "Create template",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/templates")
  public TemplateSummary createTemplate(
      Authentication authentication, @Valid @RequestBody CreateTemplate request) {
    return service.createTemplate(request, actor(authentication));
  }

  @RequiresPermission(
      value = "NOTIFICATIONS_TEMPLATE_UPDATE",
      name = "Update template",
      risk = PermissionRisk.ELEVATED)
  @PutMapping("/templates/{id}")
  public TemplateSummary updateTemplate(
      @PathVariable UUID id, @Valid @RequestBody UpdateTemplate request) {
    return service.updateTemplate(id, request);
  }

  @RequiresPermission(
      value = "NOTIFICATIONS_TEMPLATE_DECIDE",
      name = "Decide on template",
      risk = PermissionRisk.CRITICAL)
  @PostMapping("/templates/{id}/transition")
  public TemplateSummary transitionTemplate(
      Authentication authentication,
      @PathVariable UUID id,
      @Valid @RequestBody TemplateTransition request) {
    return service.transitionTemplate(id, request, actor(authentication));
  }

  @RequiresPermission(
      value = "NOTIFICATIONS_CONSENT_RECORD",
      name = "Record consent",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/consents")
  public ConsentSummary recordConsent(@Valid @RequestBody RecordConsent request) {
    return service.recordConsent(request);
  }

  @RequiresPermission(
      value = "NOTIFICATIONS_NOTIFICATION_QUEUE",
      name = "Queue notification",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/requests")
  public RequestSummary queue(@Valid @RequestBody QueueNotification request) {
    return service.queue(request);
  }

  @RequiresPermission(
      value = "NOTIFICATIONS_NOTIFICATION_RETRY",
      name = "Retry notification",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/requests/{id}/retry")
  public RequestSummary retry(
      Authentication authentication,
      @PathVariable UUID id,
      @Valid @RequestBody ManualAction request) {
    return service.retry(id, request, actor(authentication));
  }

  @RequiresPermission(
      value = "NOTIFICATIONS_NOTIFICATION_CANCEL",
      name = "Cancel notification",
      risk = PermissionRisk.CRITICAL)
  @PostMapping("/requests/{id}/cancel")
  public RequestSummary cancel(
      Authentication authentication,
      @PathVariable UUID id,
      @Valid @RequestBody ManualAction request) {
    return service.cancel(id, request, actor(authentication));
  }

  @RequiresPermission(
      value = "NOTIFICATIONS_EVENT_RETRY",
      name = "Retry event",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/event-inbox/{id}/retry")
  public InboxSummary retryEvent(
      Authentication authentication,
      @PathVariable UUID id,
      @Valid @RequestBody ManualAction request) {
    return service.retryEvent(id, request, actor(authentication));
  }

  private UUID actor(Authentication authentication) {
    return users
        .fromAuthentication(authentication)
        .orElseThrow(() -> new IllegalStateException("Authenticated user is required."))
        .auditUserId();
  }
}
