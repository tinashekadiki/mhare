package zw.ac.uz.emhare.assessmentresults.assessment.api.controller;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import zw.ac.uz.emhare.assessmentresults.assessment.AssessmentDashboard;
import zw.ac.uz.emhare.common.security.permission.DeclaresPermissions;
import zw.ac.uz.emhare.common.security.permission.PermissionGroup;

/**
 * @author Tinashe K
 */
@RestController
@PermissionGroup(code = "ASSESSMENT_RESULTS_OPERATIONS", name = "Assessment operations")
@RequestMapping("/api/assessment-results/reports")
public class AssessmentDashboardController {
  private final AssessmentDashboard dashboard;

  public AssessmentDashboardController(AssessmentDashboard dashboard) {
    this.dashboard = dashboard;
  }

  @PreAuthorize(
      "hasAuthority('PERM_ASSESSMENT_RESULTS_OFFERING_READ')"
          + " and hasAuthority('PERM_ASSESSMENT_RESULTS_AMENDMENT_READ')"
          + " and hasAuthority('PERM_ASSESSMENT_RESULTS_BATCH_READ')"
          + " and hasAuthority('PERM_ASSESSMENT_RESULTS_DECISION_READ')")
  @DeclaresPermissions(
      existingOnly = true,
      value = {
        "ASSESSMENT_RESULTS_OFFERING_READ", "ASSESSMENT_RESULTS_AMENDMENT_READ",
        "ASSESSMENT_RESULTS_BATCH_READ", "ASSESSMENT_RESULTS_DECISION_READ"
      })
  @GetMapping("/overview")
  public AssessmentDashboard.Counts overview() {
    return dashboard.overview();
  }
}
