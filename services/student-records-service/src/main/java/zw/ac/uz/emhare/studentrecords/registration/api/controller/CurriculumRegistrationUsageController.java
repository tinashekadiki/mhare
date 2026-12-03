package zw.ac.uz.emhare.studentrecords.registration.api.controller;

import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import zw.ac.uz.emhare.common.security.permission.PermissionGroup;
import zw.ac.uz.emhare.common.security.permission.RequiresPermission;
import zw.ac.uz.emhare.studentrecords.registration.*;
import zw.ac.uz.emhare.studentrecords.registration.CurriculumRegistrationUsageService;
import zw.ac.uz.emhare.studentrecords.registration.CurriculumRegistrationUsageService.CurriculumRegistrationUsageSummary;
import zw.ac.uz.emhare.studentrecords.registration.api.model.*;

/**
 * @author Tinashe K
 */
@RestController
@PermissionGroup(code = "STUDENT_RECORDS_CURRICULUM_USAGE", name = "Curriculum registration usage")
@RequestMapping("/api/student-records/curriculum-module-usage")
public class CurriculumRegistrationUsageController {

  private final CurriculumRegistrationUsageService curriculumRegistrationUsageService;

  public CurriculumRegistrationUsageController(
      CurriculumRegistrationUsageService curriculumRegistrationUsageService) {
    this.curriculumRegistrationUsageService = curriculumRegistrationUsageService;
  }

  @RequiresPermission(
      value = "STUDENT_RECORDS_CURRICULUM_USAGE_READ",
      name = "Student records curriculum usage read")
  @GetMapping("/{curriculumModuleId}")
  public CurriculumRegistrationUsageSummary usage(
      @PathVariable("curriculumModuleId") UUID curriculumModuleId) {
    return curriculumRegistrationUsageService.usage(curriculumModuleId);
  }
}
