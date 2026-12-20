package zw.ac.uz.emhare.dining.setup.api.controller;

import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import zw.ac.uz.emhare.common.security.EmhareCurrentUserResolver;
import zw.ac.uz.emhare.common.security.permission.PermissionGroup;
import zw.ac.uz.emhare.common.security.permission.PermissionRisk;
import zw.ac.uz.emhare.common.security.permission.RequiresPermission;
import zw.ac.uz.emhare.dining.DiningDashboardService;
import zw.ac.uz.emhare.dining.setup.*;
import zw.ac.uz.emhare.dining.setup.api.model.*;
import zw.ac.uz.emhare.dining.setup.api.model.DiningSetupApiModels.*;

/**
 * @author Tinashe K
 */
@RestController
@PermissionGroup(code = "DINING_SETUP", name = "Dining setup")
@RequestMapping("/api/dining/setup")
public class DiningSetupController {
  private final DiningSetupService service;
  private final DiningDashboardService dashboard;
  private final EmhareCurrentUserResolver users;

  public DiningSetupController(
      DiningSetupService service,
      EmhareCurrentUserResolver users,
      DiningDashboardService dashboard) {
    this.dashboard = dashboard;
    this.service = service;
    this.users = users;
  }

  @RequiresPermission(value = "DINING_SETUP_READ", name = "View dining setup")
  @GetMapping("/counts")
  public DiningDashboardService.SetupCounts counts() {
    return dashboard.setup();
  }

  @RequiresPermission(value = "DINING_SETUP_READ", name = "View dining setup")
  @GetMapping
  public SetupRegister register() {
    return service.register();
  }

  @RequiresPermission(
      value = "DINING_HALL_CREATE",
      name = "Create hall",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/halls")
  public HallSummary createHall(@Valid @RequestBody CreateHall c) {
    return service.createHall(c);
  }

  @RequiresPermission(
      value = "DINING_HALL_UPDATE",
      name = "Update hall",
      risk = PermissionRisk.ELEVATED)
  @PutMapping("/halls/{id}")
  public HallSummary updateHall(@PathVariable UUID id, @Valid @RequestBody UpdateHall c) {
    return service.updateHall(id, c);
  }

  @RequiresPermission(
      value = "DINING_OPTION_CREATE",
      name = "Create option",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/meal-options")
  public MealOptionSummary createOption(@Valid @RequestBody CreateMealOption c) {
    return service.createOption(c);
  }

  @RequiresPermission(
      value = "DINING_OPTION_UPDATE",
      name = "Update option",
      risk = PermissionRisk.ELEVATED)
  @PutMapping("/meal-options/{id}")
  public MealOptionSummary updateOption(
      @PathVariable UUID id, @Valid @RequestBody UpdateMealOption c) {
    return service.updateOption(id, c);
  }

  @RequiresPermission(
      value = "DINING_TIME_CREATE",
      name = "Create time",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/service-times")
  public ServiceTimeSummary createTime(@Valid @RequestBody CreateServiceTime c) {
    return service.createTime(c);
  }

  @RequiresPermission(
      value = "DINING_TIME_UPDATE",
      name = "Update time",
      risk = PermissionRisk.ELEVATED)
  @PutMapping("/service-times/{id}")
  public ServiceTimeSummary updateTime(
      @PathVariable UUID id, @Valid @RequestBody UpdateServiceTime c) {
    return service.updateTime(id, c);
  }

  @RequiresPermission(
      value = "DINING_PLAN_CREATE",
      name = "Create plan",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/plans")
  public PlanSummary createPlan(Authentication a, @Valid @RequestBody CreatePlan c) {
    return service.createPlan(c, actor(a));
  }

  @RequiresPermission(
      value = "DINING_PLAN_MEAL_CREATE",
      name = "Create plan meal",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/plans/{id}/meals")
  public PlanMealSummary addPlanMeal(@PathVariable UUID id, @Valid @RequestBody AddPlanMeal c) {
    return service.addPlanMeal(id, c);
  }

  @RequiresPermission(
      value = "DINING_PLAN_DECIDE",
      name = "Decide on plan",
      risk = PermissionRisk.CRITICAL)
  @PostMapping("/plans/{id}/transition")
  public PlanSummary transitionPlan(
      Authentication a, @PathVariable UUID id, @Valid @RequestBody PlanTransition c) {
    return service.transitionPlan(id, c, actor(a));
  }

  @RequiresPermission(
      value = "DINING_ASSIGNMENT_RULE_CREATE",
      name = "Create assignment rule",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/hall-assignment-rules")
  public HallAssignmentRuleSummary createAssignmentRule(
      @Valid @RequestBody CreateHallAssignmentRule c) {
    return service.createAssignmentRule(c);
  }

  @RequiresPermission(
      value = "DINING_ASSIGNMENT_RULE_UPDATE",
      name = "Update assignment rule",
      risk = PermissionRisk.ELEVATED)
  @PutMapping("/hall-assignment-rules/{id}")
  public HallAssignmentRuleSummary updateAssignmentRule(
      @PathVariable UUID id, @Valid @RequestBody UpdateHallAssignmentRule c) {
    return service.updateAssignmentRule(id, c);
  }

  @RequiresPermission(
      value = "DINING_ATTENDANT_ASSIGNMENT_CREATE",
      name = "Create attendant assignment",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/attendant-assignments")
  public AttendantAssignmentSummary createAttendantAssignment(
      @Valid @RequestBody CreateAttendantAssignment c) {
    return service.createAttendantAssignment(c);
  }

  @RequiresPermission(
      value = "DINING_ATTENDANT_ASSIGNMENT_UPDATE",
      name = "Update attendant assignment",
      risk = PermissionRisk.ELEVATED)
  @PutMapping("/attendant-assignments/{id}")
  public AttendantAssignmentSummary updateAttendantAssignment(
      @PathVariable UUID id, @Valid @RequestBody UpdateAttendantAssignment c) {
    return service.updateAttendantAssignment(id, c);
  }

  private UUID actor(Authentication a) {
    return users
        .fromAuthentication(a)
        .orElseThrow(() -> new IllegalStateException("Authenticated user is required."))
        .auditUserId();
  }
}
