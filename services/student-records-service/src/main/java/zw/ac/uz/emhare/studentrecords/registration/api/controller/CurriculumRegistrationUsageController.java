package zw.ac.uz.emhare.studentrecords.registration.api.controller;

import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import zw.ac.uz.emhare.studentrecords.registration.*;
import zw.ac.uz.emhare.studentrecords.registration.CurriculumRegistrationUsageService;
import zw.ac.uz.emhare.studentrecords.registration.CurriculumRegistrationUsageService.CurriculumRegistrationUsageSummary;
import zw.ac.uz.emhare.studentrecords.registration.api.model.*;

/**
 * @author Tinashe K
 */
@RestController
@RequestMapping("/api/student-records/curriculum-module-usage")
@PreAuthorize("@studentRecordsRbac.has(authentication, 'STUDENT_RECORDS_CURRICULUM_USAGE_READ')")
public class CurriculumRegistrationUsageController {

  private final CurriculumRegistrationUsageService curriculumRegistrationUsageService;

  public CurriculumRegistrationUsageController(
      CurriculumRegistrationUsageService curriculumRegistrationUsageService) {
    this.curriculumRegistrationUsageService = curriculumRegistrationUsageService;
  }

  @GetMapping("/{curriculumModuleId}")
  public CurriculumRegistrationUsageSummary usage(
      @PathVariable("curriculumModuleId") UUID curriculumModuleId) {
    return curriculumRegistrationUsageService.usage(curriculumModuleId);
  }
}
