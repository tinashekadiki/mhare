package zw.ac.uz.emhare.notifications.api.controller;

import java.util.Map;
import org.springframework.web.bind.annotation.*;
import zw.ac.uz.emhare.common.security.permission.PermissionGroup;
import zw.ac.uz.emhare.common.security.permission.RequiresPermission;
import zw.ac.uz.emhare.notifications.NotificationRegister;
import zw.ac.uz.emhare.notifications.NotificationRegister.Result;

/**
 * @author Tinashe K
 */
@RestController
@PermissionGroup(code = "NOTIFICATIONS_DELIVERY", name = "Notification delivery")
@RequestMapping("/api/notifications")
public class NotificationRegisterController {
  private final NotificationRegister register;

  public NotificationRegisterController(NotificationRegister register) {
    this.register = register;
  }

  @RequiresPermission(value = "NOTIFICATIONS_NOTIFICATION_READ", name = "View notification")
  @GetMapping("/summary")
  public Map<String, Long> summary() {
    return register.summary();
  }

  @RequiresPermission(value = "NOTIFICATIONS_NOTIFICATION_READ", name = "View notification")
  @GetMapping("/registers/{dataset}")
  public Result read(
      @PathVariable String dataset,
      @RequestParam Map<String, String> params,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "25") int size) {
    return register.read(dataset, params, page, size);
  }

  @RequiresPermission(value = "NOTIFICATIONS_NOTIFICATION_READ", name = "View notification")
  @GetMapping("/lookups/templates")
  public Result templates(
      @RequestParam Map<String, String> params,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "25") int size) {
    return register.templates(params, page, size);
  }
}
