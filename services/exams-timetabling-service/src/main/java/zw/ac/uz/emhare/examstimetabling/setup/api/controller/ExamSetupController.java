package zw.ac.uz.emhare.examstimetabling.setup.api.controller;

import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import zw.ac.uz.emhare.common.security.EmhareCurrentUserResolver;
import zw.ac.uz.emhare.common.security.permission.PermissionGroup;
import zw.ac.uz.emhare.common.security.permission.PermissionRisk;
import zw.ac.uz.emhare.common.security.permission.RequiresPermission;
import zw.ac.uz.emhare.examstimetabling.ExamDashboardService;
import zw.ac.uz.emhare.examstimetabling.setup.*;
import zw.ac.uz.emhare.examstimetabling.setup.api.model.*;
import zw.ac.uz.emhare.examstimetabling.setup.api.model.ExamSetupApiModels.*;

/**
 * @author Tinashe K
 */
@RestController
@PermissionGroup(code = "EXAMS_SETUP", name = "Exam setup")
@RequestMapping("/api/exams/setup")
public class ExamSetupController {
  private final ExamSetupService service;
  private final ExamDashboardService dashboard;
  private final EmhareCurrentUserResolver currentUserResolver;

  public ExamSetupController(
      ExamSetupService service,
      EmhareCurrentUserResolver currentUserResolver,
      ExamDashboardService dashboard) {
    this.dashboard = dashboard;
    this.service = service;
    this.currentUserResolver = currentUserResolver;
  }

  @RequiresPermission(value = "EXAMS_SETUP_READ", name = "View exam setup")
  @GetMapping("/counts")
  public ExamDashboardService.SetupCounts counts() {
    return dashboard.setup();
  }

  @RequiresPermission(value = "EXAMS_SETUP_READ", name = "View exam setup")
  @GetMapping
  public SetupRegister register() {
    return service.register();
  }

  @RequiresPermission(
      value = "EXAMS_VENUE_TYPE_CREATE",
      name = "Create venue type",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/venue-types")
  public VenueTypeSummary createVenueType(@Valid @RequestBody CreateVenueType request) {
    return service.createVenueType(request);
  }

  @RequiresPermission(
      value = "EXAMS_VENUE_CREATE",
      name = "Create venue",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/venues")
  public VenueSummary createVenue(@Valid @RequestBody CreateVenue request) {
    return service.createVenue(request);
  }

  @RequiresPermission(
      value = "EXAMS_AVAILABILITY_CREATE",
      name = "Create availability",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/venues/{id}/availability")
  public VenueSummary addAvailability(
      @PathVariable UUID id, @Valid @RequestBody AddAvailability request) {
    return service.addAvailability(id, request);
  }

  @RequiresPermission(
      value = "EXAMS_SESSION_CREATE",
      name = "Create session",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/sessions")
  public SessionSummary createSession(@Valid @RequestBody CreateSession request) {
    return service.createSession(request);
  }

  @RequiresPermission(
      value = "EXAMS_SLOT_CREATE",
      name = "Create slot",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/sessions/{id}/slots")
  public SessionSummary addSlot(@PathVariable UUID id, @Valid @RequestBody CreateSlot request) {
    return service.addSlot(id, request);
  }

  @RequiresPermission(
      value = "EXAMS_SESSION_APPROVE",
      name = "Approve session",
      risk = PermissionRisk.CRITICAL)
  @PostMapping("/sessions/{id}/approve")
  public SessionSummary approveSession(
      Authentication authentication,
      @PathVariable UUID id,
      @Valid @RequestBody WorkflowDecision request) {
    return service.approveSession(id, request, actor(authentication));
  }

  @RequiresPermission(
      value = "EXAMS_REQUIREMENT_CREATE",
      name = "Create requirement",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/requirements")
  public RequirementSummary createRequirement(@Valid @RequestBody CreateRequirement request) {
    return service.createRequirement(request);
  }

  @RequiresPermission(
      value = "EXAMS_REQUIREMENT_APPROVE",
      name = "Approve requirement",
      risk = PermissionRisk.CRITICAL)
  @PostMapping("/requirements/{id}/approve")
  public RequirementSummary approveRequirement(
      Authentication authentication,
      @PathVariable UUID id,
      @Valid @RequestBody WorkflowDecision request) {
    return service.approveRequirement(id, request, actor(authentication));
  }

  private UUID actor(Authentication authentication) {
    return currentUserResolver
        .fromAuthentication(authentication)
        .orElseThrow(() -> new IllegalStateException("Authenticated user is required."))
        .auditUserId();
  }
}
