package zw.ac.uz.emhare.examstimetabling.invigilation.api.controller;

import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import zw.ac.uz.emhare.common.security.EmhareCurrentUserResolver;
import zw.ac.uz.emhare.common.security.permission.PermissionGroup;
import zw.ac.uz.emhare.common.security.permission.PermissionRisk;
import zw.ac.uz.emhare.common.security.permission.RequiresPermission;
import zw.ac.uz.emhare.examstimetabling.ExamDashboardService;
import zw.ac.uz.emhare.examstimetabling.invigilation.*;
import zw.ac.uz.emhare.examstimetabling.invigilation.api.model.*;
import zw.ac.uz.emhare.examstimetabling.invigilation.api.model.ExamInvigilationApiModels.*;

/**
 * @author Tinashe K
 */
@RestController
@PermissionGroup(code = "EXAMS_INVIGILATION", name = "Invigilation")
@RequestMapping("/api/exams/invigilation")
public class ExamInvigilationController {
  private final GovernedExamInvigilationService invigilationService;
  private final ExamDashboardService dashboard;
  private final EmhareCurrentUserResolver currentUserResolver;

  public ExamInvigilationController(
      GovernedExamInvigilationService invigilationService,
      EmhareCurrentUserResolver currentUserResolver,
      ExamDashboardService dashboard) {
    this.dashboard = dashboard;
    this.invigilationService = invigilationService;
    this.currentUserResolver = currentUserResolver;
  }

  @RequiresPermission(value = "EXAMS_INVIGILATION_READ", name = "View exam invigilation")
  @GetMapping("/counts")
  public ExamDashboardService.InvigilationCounts counts() {
    return dashboard.invigilation();
  }

  @RequiresPermission(value = "EXAMS_INVIGILATION_READ", name = "View exam invigilation")
  @GetMapping
  public InvigilationWorkspace workspace() {
    return invigilationService.workspace();
  }

  @RequiresPermission(
      value = "EXAMS_INVIGILATION_OPEN",
      name = "Open exam invigilation",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/venue-allocations/{venueAllocationId}/attendance-session")
  public AttendanceSessionSummary open(
      Authentication authentication,
      @PathVariable UUID venueAllocationId,
      @Valid @RequestBody OpenAttendanceSession request) {
    return invigilationService.open(venueAllocationId, request, actor(authentication));
  }

  @RequiresPermission(
      value = "EXAMS_INVIGILATION_RECORD",
      name = "Record exam invigilation",
      risk = PermissionRisk.ELEVATED)
  @PutMapping("/attendance-records/{attendanceRecordId}")
  public AttendanceSessionSummary record(
      Authentication authentication,
      @PathVariable UUID attendanceRecordId,
      @Valid @RequestBody RecordAttendance request) {
    return invigilationService.recordAttendance(attendanceRecordId, request, actor(authentication));
  }

  @RequiresPermission(
      value = "EXAMS_INVIGILATION_CLOSE",
      name = "Close exam invigilation",
      risk = PermissionRisk.CRITICAL)
  @PostMapping("/attendance-sessions/{attendanceSessionId}/close")
  public AttendanceSessionSummary close(
      Authentication authentication,
      @PathVariable UUID attendanceSessionId,
      @Valid @RequestBody CloseAttendanceSession request) {
    return invigilationService.close(attendanceSessionId, request, actor(authentication));
  }

  @RequiresPermission(
      value = "EXAMS_INCIDENT_REPORT",
      name = "Report incident",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/attendance-sessions/{attendanceSessionId}/incidents")
  public AttendanceSessionSummary reportIncident(
      Authentication authentication,
      @PathVariable UUID attendanceSessionId,
      @Valid @RequestBody ReportIncident request) {
    return invigilationService.reportIncident(attendanceSessionId, request, actor(authentication));
  }

  @RequiresPermission(
      value = "EXAMS_INCIDENT_DECIDE",
      name = "Decide on incident",
      risk = PermissionRisk.CRITICAL)
  @PostMapping("/incidents/{incidentId}/{action:review|resolve}")
  public AttendanceSessionSummary moveIncident(
      Authentication authentication,
      @PathVariable UUID incidentId,
      @PathVariable String action,
      @Valid @RequestBody IncidentWorkflowDecision request) {
    return invigilationService.moveIncident(incidentId, action, request, actor(authentication));
  }

  private UUID actor(Authentication authentication) {
    return currentUserResolver
        .fromAuthentication(authentication)
        .orElseThrow(() -> new IllegalStateException("Authenticated user is required."))
        .auditUserId();
  }
}
