package zw.ac.uz.emhare.accommodation.setup.api.controller;

import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import zw.ac.uz.emhare.accommodation.AccommodationDashboardService;
import zw.ac.uz.emhare.accommodation.setup.*;
import zw.ac.uz.emhare.accommodation.setup.api.model.*;
import zw.ac.uz.emhare.accommodation.setup.api.model.AccommodationSetupApiModels.*;
import zw.ac.uz.emhare.common.security.EmhareCurrentUserResolver;
import zw.ac.uz.emhare.common.security.permission.PermissionGroup;
import zw.ac.uz.emhare.common.security.permission.PermissionRisk;
import zw.ac.uz.emhare.common.security.permission.RequiresPermission;

/**
 * @author Tinashe K
 */
@RestController
@PermissionGroup(code = "ACCOMMODATION_SETUP", name = "Accommodation setup")
@RequestMapping("/api/accommodation/setup")
public class AccommodationSetupController {
  private final AccommodationSetupService service;
  private final AccommodationDashboardService dashboard;
  private final EmhareCurrentUserResolver currentUserResolver;

  public AccommodationSetupController(
      AccommodationSetupService service,
      EmhareCurrentUserResolver currentUserResolver,
      AccommodationDashboardService dashboard) {
    this.dashboard = dashboard;
    this.service = service;
    this.currentUserResolver = currentUserResolver;
  }

  @RequiresPermission(value = "ACCOMMODATION_SETUP_READ", name = "View accommodation setup")
  @GetMapping("/counts")
  public AccommodationDashboardService.SetupCounts counts() {
    return dashboard.setup();
  }

  @RequiresPermission(value = "ACCOMMODATION_SETUP_READ", name = "View accommodation setup")
  @GetMapping
  public SetupRegister register() {
    return service.register();
  }

  @RequiresPermission(
      value = "ACCOMMODATION_PREMISE_CREATE",
      name = "Create premise",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/premises")
  public PremiseSummary createPremise(@Valid @RequestBody CreatePremise request) {
    return service.createPremise(request);
  }

  @RequiresPermission(
      value = "ACCOMMODATION_PREMISE_UPDATE",
      name = "Update premise",
      risk = PermissionRisk.ELEVATED)
  @PutMapping("/premises/{id}")
  public PremiseSummary updatePremise(
      @PathVariable UUID id, @Valid @RequestBody UpdatePremise request) {
    return service.updatePremise(id, request);
  }

  @RequiresPermission(
      value = "ACCOMMODATION_ROOM_TYPE_CREATE",
      name = "Create room type",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/room-types")
  public RoomTypeSummary createRoomType(@Valid @RequestBody CreateRoomType request) {
    return service.createRoomType(request);
  }

  @RequiresPermission(
      value = "ACCOMMODATION_ROOM_TYPE_UPDATE",
      name = "Update room type",
      risk = PermissionRisk.ELEVATED)
  @PutMapping("/room-types/{id}")
  public RoomTypeSummary updateRoomType(
      @PathVariable UUID id, @Valid @RequestBody UpdateRoomType request) {
    return service.updateRoomType(id, request);
  }

  @RequiresPermission(
      value = "ACCOMMODATION_RESIDENCE_HALL_CREATE",
      name = "Create residence hall",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/residence-halls")
  public ResidenceHallSummary createResidenceHall(@Valid @RequestBody CreateResidenceHall request) {
    return service.createResidenceHall(request);
  }

  @RequiresPermission(
      value = "ACCOMMODATION_RESIDENCE_HALL_UPDATE",
      name = "Update residence hall",
      risk = PermissionRisk.ELEVATED)
  @PutMapping("/residence-halls/{id}")
  public ResidenceHallSummary updateResidenceHall(
      @PathVariable UUID id, @Valid @RequestBody UpdateResidenceHall request) {
    return service.updateResidenceHall(id, request);
  }

  @RequiresPermission(
      value = "ACCOMMODATION_ROOM_CREATE",
      name = "Create room",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/rooms")
  public RoomSummary createRoom(@Valid @RequestBody CreateRoom request) {
    return service.createRoom(request);
  }

  @RequiresPermission(
      value = "ACCOMMODATION_ROOM_UPDATE",
      name = "Update room",
      risk = PermissionRisk.ELEVATED)
  @PutMapping("/rooms/{id}")
  public RoomSummary updateRoom(@PathVariable UUID id, @Valid @RequestBody UpdateRoom request) {
    return service.updateRoom(id, request);
  }

  @RequiresPermission(
      value = "ACCOMMODATION_APPLICATION_PERIOD_CREATE",
      name = "Create application period",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/application-periods")
  public ApplicationPeriodSummary createApplicationPeriod(
      Authentication authentication, @Valid @RequestBody CreateApplicationPeriod request) {
    return service.createApplicationPeriod(request, actor(authentication));
  }

  @RequiresPermission(
      value = "ACCOMMODATION_APPLICATION_PERIOD_UPDATE",
      name = "Update application period",
      risk = PermissionRisk.ELEVATED)
  @PutMapping("/application-periods/{id}")
  public ApplicationPeriodSummary updateApplicationPeriod(
      @PathVariable UUID id, @Valid @RequestBody UpdateApplicationPeriod request) {
    return service.updateApplicationPeriod(id, request);
  }

  @RequiresPermission(
      value = "ACCOMMODATION_APPLICATION_PERIOD_DECIDE",
      name = "Decide on application period",
      risk = PermissionRisk.CRITICAL)
  @PostMapping("/application-periods/{id}/transition")
  public ApplicationPeriodSummary transitionApplicationPeriod(
      Authentication authentication,
      @PathVariable UUID id,
      @Valid @RequestBody PeriodTransition request) {
    return service.transitionApplicationPeriod(id, request, actor(authentication));
  }

  private UUID actor(Authentication authentication) {
    return currentUserResolver
        .fromAuthentication(authentication)
        .orElseThrow(() -> new IllegalStateException("Authenticated user is required."))
        .auditUserId();
  }
}
