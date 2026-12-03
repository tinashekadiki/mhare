package zw.ac.uz.emhare.assessmentresults.result.api.controller;

import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import zw.ac.uz.emhare.assessmentresults.result.*;
import zw.ac.uz.emhare.assessmentresults.result.CurriculumResultUsageService.CurriculumResultUsageSummary;
import zw.ac.uz.emhare.assessmentresults.result.api.model.*;
import zw.ac.uz.emhare.common.security.permission.PermissionGroup;
import zw.ac.uz.emhare.common.security.permission.RequiresPermission;

/**
 * @author Tinashe K
 */
@RestController
@PermissionGroup(code = "ASSESSMENT_RESULTS_CURRICULUM_USAGE", name = "Curriculum result usage")
@RequestMapping("/api/results/curriculum-module-usage")
public class CurriculumResultUsageController {

  private final CurriculumResultUsageService curriculumResultUsageService;

  public CurriculumResultUsageController(
      CurriculumResultUsageService curriculumResultUsageService) {
    this.curriculumResultUsageService = curriculumResultUsageService;
  }

  @RequiresPermission(value = "ASSESSMENT_RESULTS_USAGE_READ", name = "View usage")
  @GetMapping("/{curriculumModuleId}")
  public CurriculumResultUsageSummary usage(
      @PathVariable("curriculumModuleId") UUID curriculumModuleId) {
    return curriculumResultUsageService.usage(curriculumModuleId);
  }
}
