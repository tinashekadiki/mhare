package zw.ac.uz.emhare.notifications.api.controller;

import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;
import zw.ac.uz.emhare.common.security.permission.*;
import zw.ac.uz.emhare.notifications.ChannelDeliveryService;
import zw.ac.uz.emhare.notifications.api.model.ChannelSettings.*;
import zw.ac.uz.emhare.notifications.domain.model.NotificationChannelDefaults.Channel;

/**
 * @author Tinashe K
 */
@RestController
@PermissionGroup(code = "NOTIFICATIONS_DELIVERY", name = "Notification delivery")
@RequestMapping("/api/notifications/defaults/{channel}")
public class NotificationDefaultsController {
  private final ChannelDeliveryService service;

  public NotificationDefaultsController(ChannelDeliveryService service) {
    this.service = service;
  }

  @GetMapping
  @RequiresPermission(
      value = "NOTIFICATIONS_DEFAULTS_MANAGE",
      name = "Manage email and SMS defaults",
      risk = PermissionRisk.CRITICAL)
  public Summary read(@PathVariable Channel channel) {
    return service.read(channel);
  }

  @PutMapping
  @RequiresPermission(
      value = "NOTIFICATIONS_DEFAULTS_MANAGE",
      name = "Manage email and SMS defaults",
      risk = PermissionRisk.CRITICAL)
  public Summary save(@PathVariable Channel channel, @Valid @RequestBody Update update) {
    return service.save(channel, update);
  }

  @PostMapping("/test")
  @RequiresPermission(
      value = "NOTIFICATIONS_DEFAULTS_MANAGE",
      name = "Manage email and SMS defaults",
      risk = PermissionRisk.CRITICAL)
  public Result test(@PathVariable Channel channel, @Valid @RequestBody Probe probe) {
    return service.test(channel, probe);
  }
}
