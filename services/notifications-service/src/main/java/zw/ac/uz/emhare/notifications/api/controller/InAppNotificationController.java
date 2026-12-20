package zw.ac.uz.emhare.notifications.api.controller;

import jakarta.validation.Valid;
import java.util.Map;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import zw.ac.uz.emhare.common.persistence.CampusRegister;
import zw.ac.uz.emhare.common.security.EmhareCurrentUserResolver;
import zw.ac.uz.emhare.common.security.permission.PublicEndpoint;
import zw.ac.uz.emhare.notifications.*;
import zw.ac.uz.emhare.notifications.api.model.*;
import zw.ac.uz.emhare.notifications.api.model.NotificationApiModels.InAppSummary;
import zw.ac.uz.emhare.notifications.api.model.NotificationApiModels.MarkInAppRead;

/** Recipient-owned in-application notification inbox. @author Tinashe K */
@RestController
@RequestMapping("/api/notifications/my-inbox")
public class InAppNotificationController {
  private final NotificationRegister register;
  private final NotificationService notificationService;
  private final EmhareCurrentUserResolver currentUserResolver;

  public InAppNotificationController(
      NotificationRegister register,
      NotificationService notificationService,
      EmhareCurrentUserResolver currentUserResolver) {
    this.register = register;
    this.notificationService = notificationService;
    this.currentUserResolver = currentUserResolver;
  }

  @PreAuthorize("isAuthenticated()")
  @PublicEndpoint("Readable by any signed-in user; unchanged by ADR-0023.")
  @GetMapping
  public CampusRegister.Page list(
      Authentication authentication, @RequestParam Map<String, String> params) {
    return register.inbox(actor(authentication), params);
  }

  @PreAuthorize("isAuthenticated()")
  @PublicEndpoint("Count only the authenticated recipient's unread messages.")
  @GetMapping("/unread-count")
  public long unread(Authentication authentication) {
    return register.unread(actor(authentication));
  }

  @PreAuthorize("isAuthenticated()")
  @PublicEndpoint("Readable by any signed-in user; unchanged by ADR-0023.")
  @PatchMapping("/{notificationId}/read")
  public InAppSummary markRead(
      Authentication authentication,
      @PathVariable UUID notificationId,
      @Valid @RequestBody MarkInAppRead request) {
    return notificationService.markInAppRead(
        notificationId, actor(authentication), request.expectedVersion());
  }

  private UUID actor(Authentication authentication) {
    return currentUserResolver
        .fromAuthentication(authentication)
        .orElseThrow(() -> new IllegalStateException("Authenticated user is required."))
        .auditUserId();
  }
}
