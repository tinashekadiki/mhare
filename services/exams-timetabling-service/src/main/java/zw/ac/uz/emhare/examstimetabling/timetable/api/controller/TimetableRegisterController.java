package zw.ac.uz.emhare.examstimetabling.timetable.api.controller;

import java.util.Map;
import java.util.UUID;
import org.springframework.web.bind.annotation.*;
import zw.ac.uz.emhare.common.security.permission.PermissionGroup;
import zw.ac.uz.emhare.common.security.permission.RequiresPermission;
import zw.ac.uz.emhare.examstimetabling.timetable.TimetableRegisterService;
import zw.ac.uz.emhare.examstimetabling.timetable.TimetableRegisterService.*;
import zw.ac.uz.emhare.examstimetabling.timetable.api.model.ExamTimetableApiModels.*;

/**
 * @author Tinashe K
 */
@RestController
@PermissionGroup(code = "EXAMS_TIMETABLES", name = "Exam timetables")
@RequestMapping("/api/timetabling")
public class TimetableRegisterController {
  private final TimetableRegisterService service;

  public TimetableRegisterController(TimetableRegisterService service) {
    this.service = service;
  }

  @RequiresPermission(value = "EXAMS_RUN_READ", name = "View run")
  @GetMapping("/runs/register")
  public RegisterPage<RunSummary> runs(
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "25") int size,
      @RequestParam(required = false) UUID academicPeriodId,
      @RequestParam(required = false) UUID id,
      @RequestParam(defaultValue = "ALL") String status,
      @RequestParam Map<String, String> parameters) {
    return service.runs(page, size, academicPeriodId, id, status, parameters);
  }

  @RequiresPermission(value = "EXAMS_RUN_READ", name = "View run")
  @GetMapping("/runs/summary")
  public Map<String, Long> summary(@RequestParam(required = false) UUID academicPeriodId) {
    return service.summary(academicPeriodId);
  }

  @RequiresPermission(value = "EXAMS_RUN_READ", name = "View run")
  @GetMapping("/runs/{runId}/entries")
  public RegisterPage<MasterEntrySummary> entries(
      @PathVariable UUID runId,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "25") int size,
      @RequestParam Map<String, String> parameters) {
    return service.entries(runId, page, size, parameters);
  }
}
