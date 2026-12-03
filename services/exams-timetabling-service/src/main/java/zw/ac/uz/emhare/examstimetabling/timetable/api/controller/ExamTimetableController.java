package zw.ac.uz.emhare.examstimetabling.timetable.api.controller;

import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import zw.ac.uz.emhare.common.security.EmhareCurrentUserResolver;
import zw.ac.uz.emhare.common.security.permission.PermissionGroup;
import zw.ac.uz.emhare.common.security.permission.PermissionRisk;
import zw.ac.uz.emhare.common.security.permission.RequiresPermission;
import zw.ac.uz.emhare.examstimetabling.timetable.*;
import zw.ac.uz.emhare.examstimetabling.timetable.api.model.*;
import zw.ac.uz.emhare.examstimetabling.timetable.api.model.ExamTimetableApiModels.*;

/**
 * @author Tinashe K
 */
@RestController
@PermissionGroup(code = "EXAMS_TIMETABLES", name = "Exam timetables")
@RequestMapping("/api/timetabling")
public class ExamTimetableController {
  private final GovernedExamTimetableService service;
  private final EmhareCurrentUserResolver currentUserResolver;

  public ExamTimetableController(
      GovernedExamTimetableService service, EmhareCurrentUserResolver currentUserResolver) {
    this.service = service;
    this.currentUserResolver = currentUserResolver;
  }

  @RequiresPermission(value = "EXAMS_RUN_READ", name = "View run")
  @GetMapping("/runs")
  public List<RunSummary> runs() {
    return service.runs();
  }

  @RequiresPermission(
      value = "EXAMS_TIMETABLE_GENERATE",
      name = "Generate exam timetable",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/runs")
  public RunSummary generate(
      Authentication authentication, @Valid @RequestBody GenerateTimetable request) {
    return service.generate(request, actor(authentication));
  }

  @RequiresPermission(
      value = "EXAMS_TIMETABLE_DECIDE",
      name = "Decide on exam timetable",
      risk = PermissionRisk.CRITICAL)
  @PostMapping("/runs/{id}/{action:review|approve|publish|reject}")
  public RunSummary move(
      Authentication authentication,
      @PathVariable UUID id,
      @PathVariable String action,
      @Valid @RequestBody WorkflowDecision request) {
    return service.move(id, action, request, actor(authentication));
  }

  @RequiresPermission(value = "EXAMS_STUDENT_TIMETABLE_READ", name = "View student timetable")
  @GetMapping("/students/{studentId}")
  public List<StudentEntrySummary> studentTimetable(@PathVariable UUID studentId) {
    return service.publishedStudentTimetable(studentId);
  }

  private UUID actor(Authentication authentication) {
    return currentUserResolver
        .fromAuthentication(authentication)
        .orElseThrow(() -> new IllegalStateException("Authenticated user is required."))
        .auditUserId();
  }
}
