package zw.ac.uz.emhare.dining.operations.api.controller;

import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import zw.ac.uz.emhare.common.security.EmhareCurrentUserResolver;
import zw.ac.uz.emhare.common.security.permission.PermissionGroup;
import zw.ac.uz.emhare.common.security.permission.PermissionRisk;
import zw.ac.uz.emhare.common.security.permission.RequiresPermission;
import zw.ac.uz.emhare.dining.DiningDashboardService;
import zw.ac.uz.emhare.dining.operations.*;
import zw.ac.uz.emhare.dining.operations.api.model.*;
import zw.ac.uz.emhare.dining.operations.api.model.DiningOperationsApiModels.*;

/**
 * @author Tinashe K
 */
@RestController
@PermissionGroup(code = "DINING_OPERATIONS", name = "Dining operations")
@RequestMapping("/api/dining/operations")
public class DiningOperationsController {
  private final DiningOperationsService service;
  private final DiningDashboardService dashboard;
  private final EmhareCurrentUserResolver users;

  public DiningOperationsController(
      DiningOperationsService service,
      EmhareCurrentUserResolver users,
      DiningDashboardService dashboard) {
    this.dashboard = dashboard;
    this.service = service;
    this.users = users;
  }

  @RequiresPermission(value = "DINING_OPERATION_READ", name = "View dining operation")
  @GetMapping("/counts")
  public DiningDashboardService.OperationsCounts counts() {
    return dashboard.operations();
  }

  @RequiresPermission(value = "DINING_OPERATION_READ", name = "View dining operation")
  @GetMapping
  public OperationsRegister register() {
    return service.register();
  }

  @RequiresPermission(
      value = "DINING_ASSIGNMENT_PREPARE",
      name = "Prepare assignment",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/assignments")
  public AssignmentSummary prepareAssignment(
      Authentication a, @Valid @RequestBody PrepareAssignment c) {
    return service.prepareAssignment(c, actor(a));
  }

  @RequiresPermission(
      value = "DINING_ASSIGNMENT_DECIDE",
      name = "Decide on assignment",
      risk = PermissionRisk.CRITICAL)
  @PostMapping("/assignments/{id}/{action:activate|suspend|resume|end|cancel}")
  public AssignmentSummary assignmentAction(
      Authentication a,
      @PathVariable UUID id,
      @PathVariable String action,
      @Valid @RequestBody AssignmentAction c) {
    return service.assignmentAction(id, action, c, actor(a));
  }

  @RequiresPermission(
      value = "DINING_DIETARY_RECORD",
      name = "Record dietary",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/dietary-requirements")
  public DietarySummary recordDietary(
      Authentication a, @Valid @RequestBody RecordDietaryRequirement c) {
    return service.recordDietary(c, actor(a));
  }

  @RequiresPermission(
      value = "DINING_DIETARY_RESOLVE",
      name = "Resolve dietary",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/dietary-requirements/{id}/resolve")
  public DietarySummary resolveDietary(
      Authentication a, @PathVariable UUID id, @Valid @RequestBody ResolveDietaryRequirement c) {
    return service.resolveDietary(id, c, actor(a));
  }

  @RequiresPermission(
      value = "DINING_SESSION_PLAN",
      name = "Plan session",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/sessions")
  public SessionSummary planSession(Authentication a, @Valid @RequestBody PlanMealSession c) {
    return service.planSession(c, actor(a));
  }

  @RequiresPermission(
      value = "DINING_SESSION_DECIDE",
      name = "Decide on session",
      risk = PermissionRisk.CRITICAL)
  @PostMapping("/sessions/{id}/{action:open|close}")
  public SessionSummary sessionAction(
      Authentication a,
      @PathVariable UUID id,
      @PathVariable String action,
      @Valid @RequestBody SessionAction c) {
    return service.sessionAction(id, action, c, actor(a));
  }

  @RequiresPermission(
      value = "DINING_SESSION_RECONCILE",
      name = "Reconcile session",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/sessions/{id}/reconcile")
  public SessionSummary reconcileSession(
      Authentication a, @PathVariable UUID id, @Valid @RequestBody ReconcileSession c) {
    return service.reconcileSession(id, c, actor(a));
  }

  @RequiresPermission(
      value = "DINING_ATTENDANCE_CAPTURE",
      name = "Capture attendance",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/attendance")
  public AttendanceSummary captureAttendance(
      Authentication a, @Valid @RequestBody CaptureAttendance c) {
    return service.captureAttendance(c, actor(a));
  }

  @RequiresPermission(
      value = "DINING_ATTENDANCE_REVERSE",
      name = "Reverse attendance",
      risk = PermissionRisk.CRITICAL)
  @PostMapping("/attendance/{id}/reverse")
  public ReversalSummary reverseAttendance(
      Authentication a, @PathVariable UUID id, @Valid @RequestBody ReverseAttendance c) {
    return service.reverseAttendance(id, c, actor(a));
  }

  private UUID actor(Authentication a) {
    return users
        .fromAuthentication(a)
        .orElseThrow(() -> new IllegalStateException("Authenticated user is required."))
        .auditUserId();
  }
}
