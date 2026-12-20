package zw.ac.uz.emhare.accommodation.operations.api.controller;

import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import zw.ac.uz.emhare.accommodation.AccommodationDashboardService;
import zw.ac.uz.emhare.accommodation.operations.*;
import zw.ac.uz.emhare.accommodation.operations.api.model.*;
import zw.ac.uz.emhare.accommodation.operations.api.model.AccommodationOperationsApiModels.*;
import zw.ac.uz.emhare.common.security.EmhareCurrentUserResolver;
import zw.ac.uz.emhare.common.security.permission.PermissionGroup;
import zw.ac.uz.emhare.common.security.permission.PermissionRisk;
import zw.ac.uz.emhare.common.security.permission.RequiresPermission;

/**
 * @author Tinashe K
 */
@RestController
@PermissionGroup(code = "ACCOMMODATION_OPERATIONS", name = "Accommodation operations")
@RequestMapping("/api/accommodation/operations")
public class AccommodationOperationsController {
  private final AccommodationOperationsService service;
  private final AccommodationDashboardService dashboard;
  private final EmhareCurrentUserResolver currentUserResolver;

  public AccommodationOperationsController(
      AccommodationOperationsService service,
      EmhareCurrentUserResolver currentUserResolver,
      AccommodationDashboardService dashboard) {
    this.dashboard = dashboard;
    this.service = service;
    this.currentUserResolver = currentUserResolver;
  }

  @RequiresPermission(value = "ACCOMMODATION_OPERATION_READ", name = "View accommodation operation")
  @GetMapping("/counts")
  public AccommodationDashboardService.OperationsCounts counts() {
    return dashboard.operations();
  }

  @RequiresPermission(value = "ACCOMMODATION_OPERATION_READ", name = "View accommodation operation")
  @GetMapping
  public OperationsRegister register() {
    return service.register();
  }

  @RequiresPermission(
      value = "ACCOMMODATION_RATE_CREATE",
      name = "Create rate",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/rates")
  public RateSummary createRate(
      Authentication authentication, @Valid @RequestBody CreateRate request) {
    return service.createRate(request, actor(authentication));
  }

  @RequiresPermission(
      value = "ACCOMMODATION_RATE_DECIDE",
      name = "Decide on rate",
      risk = PermissionRisk.CRITICAL)
  @PostMapping("/rates/{id}/transition")
  public RateSummary transitionRate(
      Authentication authentication,
      @PathVariable UUID id,
      @Valid @RequestBody RateTransition request) {
    return service.transitionRate(id, request, actor(authentication));
  }

  @RequiresPermission(
      value = "ACCOMMODATION_APPLICATION_SUBMIT",
      name = "Submit application",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/applications")
  public ApplicationSummary submitApplication(@Valid @RequestBody SubmitApplication request) {
    return service.submitApplication(request);
  }

  @RequiresPermission(
      value = "ACCOMMODATION_APPLICATION_EVALUATE",
      name = "Evaluate application",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/applications/{id}/evaluate")
  public ApplicationSummary evaluateApplication(
      Authentication authentication,
      @PathVariable UUID id,
      @Valid @RequestBody EvaluateApplication request) {
    return service.evaluateApplication(id, request, actor(authentication));
  }

  @RequiresPermission(
      value = "ACCOMMODATION_APPLICATION_WITHDRAW",
      name = "Withdraw application",
      risk = PermissionRisk.CRITICAL)
  @PostMapping("/applications/{id}/withdraw")
  public ApplicationSummary withdrawApplication(
      Authentication authentication,
      @PathVariable UUID id,
      @Valid @RequestBody WithdrawApplication request) {
    return service.withdrawApplication(id, request, actor(authentication));
  }

  @RequiresPermission(
      value = "ACCOMMODATION_ALLOCATION_PROPOSE",
      name = "Propose allocation",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/allocations")
  public AllocationSummary proposeAllocation(
      Authentication authentication, @Valid @RequestBody ProposeAllocation request) {
    return service.proposeAllocation(request, actor(authentication));
  }

  @RequiresPermission(
      value = "ACCOMMODATION_ALLOCATION_APPROVE",
      name = "Approve allocation",
      risk = PermissionRisk.CRITICAL)
  @PostMapping("/allocations/{id}/approve")
  public AllocationSummary approveAllocation(
      Authentication authentication,
      @PathVariable UUID id,
      @Valid @RequestBody AllocationAction request) {
    return service.approveAllocation(id, request, actor(authentication));
  }

  @RequiresPermission(
      value = "ACCOMMODATION_ALLOCATION_CHECKIN",
      name = "Check in allocation",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/allocations/{id}/check-in")
  public AllocationSummary checkIn(
      Authentication authentication,
      @PathVariable UUID id,
      @Valid @RequestBody AllocationAction request) {
    return service.checkIn(id, request, actor(authentication));
  }

  @RequiresPermission(
      value = "ACCOMMODATION_ALLOCATION_CHECKOUT",
      name = "Check out allocation",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/allocations/{id}/check-out")
  public AllocationSummary checkOut(
      Authentication authentication,
      @PathVariable UUID id,
      @Valid @RequestBody AllocationAction request) {
    return service.checkOut(id, request, actor(authentication));
  }

  @RequiresPermission(
      value = "ACCOMMODATION_ALLOCATION_CANCEL",
      name = "Cancel allocation",
      risk = PermissionRisk.CRITICAL)
  @PostMapping("/allocations/{id}/cancel")
  public AllocationSummary cancelAllocation(
      Authentication authentication,
      @PathVariable UUID id,
      @Valid @RequestBody AllocationAction request) {
    return service.cancelAllocation(id, request, actor(authentication));
  }

  @RequiresPermission(
      value = "ACCOMMODATION_ALLOCATION_WITHDRAW",
      name = "Withdraw allocation",
      risk = PermissionRisk.CRITICAL)
  @PostMapping("/allocations/{id}/withdraw")
  public AllocationSummary withdrawAllocation(
      Authentication authentication,
      @PathVariable UUID id,
      @Valid @RequestBody AllocationAction request) {
    return service.withdrawAllocation(id, request, actor(authentication));
  }

  private UUID actor(Authentication authentication) {
    return currentUserResolver
        .fromAuthentication(authentication)
        .orElseThrow(() -> new IllegalStateException("Authenticated user is required."))
        .auditUserId();
  }
}
