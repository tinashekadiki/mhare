package zw.ac.uz.emhare.examstimetabling.timetable.api.controller;

import java.util.Map;
import java.util.UUID;
import org.springframework.web.bind.annotation.*;
import zw.ac.uz.emhare.common.security.permission.PermissionGroup;
import zw.ac.uz.emhare.common.security.permission.RequiresPermission;
import zw.ac.uz.emhare.examstimetabling.timetable.TimetableRegisterService;
import zw.ac.uz.emhare.examstimetabling.timetable.TimetableRegisterService.*;

/**
 * @author Tinashe K
 */
@RestController
@PermissionGroup(code = "EXAMS_SETUP", name = "Exam setup")
@RequestMapping("/api/timetabling")
public class ExamSessionLookupController {
  private final TimetableRegisterService service;

  public ExamSessionLookupController(TimetableRegisterService service) {
    this.service = service;
  }

  @RequiresPermission(value = "EXAMS_SETUP_READ", name = "View exam setup")
  @GetMapping("/lookups/approvedExamSessions")
  public RegisterPage<SessionChoice> sessions(
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "25") int size,
      @RequestParam(required = false) UUID academicPeriodId,
      @RequestParam(required = false) String ids,
      @RequestParam Map<String, String> parameters) {
    return service.sessions(page, size, academicPeriodId, ids, parameters);
  }
}
