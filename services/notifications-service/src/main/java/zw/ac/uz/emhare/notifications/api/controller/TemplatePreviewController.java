package zw.ac.uz.emhare.notifications.api.controller;

import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.web.bind.annotation.*;
import zw.ac.uz.emhare.common.security.permission.*;
import zw.ac.uz.emhare.notifications.TemplatePreviewService;
import zw.ac.uz.emhare.notifications.api.model.ChannelSettings.Result;
import zw.ac.uz.emhare.notifications.api.model.TemplatePreview;

/**
 * @author Tinashe K
 */
@RestController
@PermissionGroup(code = "NOTIFICATIONS_DELIVERY", name = "Notification delivery")
@RequestMapping("/api/notifications/templates/{id}")
public class TemplatePreviewController {
  private final TemplatePreviewService service;

  public TemplatePreviewController(TemplatePreviewService service) {
    this.service = service;
  }

  @GetMapping("/preview")
  @RequiresPermission(value = "NOTIFICATIONS_NOTIFICATION_READ", name = "View notification")
  public TemplatePreview preview(@PathVariable UUID id, @RequestParam long expectedVersion) {
    return service.preview(id, expectedVersion);
  }

  @PostMapping("/test-email")
  @RequiresPermission(
      value = "NOTIFICATIONS_NOTIFICATION_QUEUE",
      name = "Queue notification",
      risk = PermissionRisk.ELEVATED)
  public Result send(@PathVariable UUID id, @Valid @RequestBody TemplatePreview.Send command) {
    return service.send(id, command);
  }
}
