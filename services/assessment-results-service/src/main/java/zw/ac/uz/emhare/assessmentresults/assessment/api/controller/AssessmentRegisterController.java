package zw.ac.uz.emhare.assessmentresults.assessment.api.controller;

import java.util.Map;
import org.springframework.web.bind.annotation.*;
import zw.ac.uz.emhare.assessmentresults.assessment.AssessmentRegister;
import zw.ac.uz.emhare.common.persistence.CampusRegister;
import zw.ac.uz.emhare.common.security.RegistrationNumberLookup;
import zw.ac.uz.emhare.common.security.permission.PermissionGroup;
import zw.ac.uz.emhare.common.security.permission.RequiresPermission;

/**
 * @author Tinashe K
 */
@RestController
@PermissionGroup(code = "ASSESSMENT_RESULTS_OPERATIONS", name = "Assessment operations")
@RequestMapping("/api/assessment-results")
public class AssessmentRegisterController {
  private final AssessmentRegister register;

  public AssessmentRegisterController(AssessmentRegister register) {
    this.register = register;
  }

  @RequiresPermission(value = "ASSESSMENT_RESULTS_OFFERING_READ", name = "View offering")
  @GetMapping({"/registers/offerings", "/offerings"})
  public CampusRegister.SummaryPage offerings(@RequestParam Map<String, String> params) {
    return register.offerings(params);
  }

  @RequiresPermission(value = "ASSESSMENT_RESULTS_OFFERING_READ", name = "View offering")
  @GetMapping("/lookups/approvedOfferings")
  public CampusRegister.Page approvedOfferings(@RequestParam Map<String, String> params) {
    return register.approvedOfferings(params);
  }

  @RequiresPermission(value = "ASSESSMENT_RESULTS_OFFERING_READ", name = "View offering")
  @GetMapping("/lookups/components")
  public CampusRegister.Page components(@RequestParam Map<String, String> params) {
    return register.components(params);
  }

  @RequiresPermission(value = "ASSESSMENT_RESULTS_ROSTER_SOURCE_READ", name = "View roster source")
  @GetMapping({"/lookups/sources", "/roster-sources"})
  public CampusRegister.Page sources(@RequestParam Map<String, String> params) {
    return register.sources(params);
  }

  @RequiresPermission(
      value = "ASSESSMENT_RESULTS_COMPONENT_ROSTER_READ",
      name = "View component roster")
  @GetMapping("/registers/roster")
  @RegistrationNumberLookup
  public CampusRegister.SummaryPage roster(@RequestParam Map<String, String> params) {
    return register.roster(params);
  }

  @RequiresPermission(value = "ASSESSMENT_RESULTS_AMENDMENT_READ", name = "View amendment")
  @GetMapping({"/registers/amendments", "/amendments"})
  public CampusRegister.SummaryPage amendments(@RequestParam Map<String, String> params) {
    return register.amendments(params);
  }

  @RequiresPermission(value = "ASSESSMENT_RESULTS_CALCULATION_READ", name = "View calculation")
  @GetMapping("/lookups/calculations")
  public CampusRegister.Page calculations(@RequestParam Map<String, String> params) {
    return register.calculations(params);
  }

  @RequiresPermission(value = "ASSESSMENT_RESULTS_OFFERING_READ", name = "View offering")
  @GetMapping("/registers/schemes")
  public CampusRegister.Page schemes(@RequestParam Map<String, String> params) {
    return register.schemes(params);
  }

  @RequiresPermission(value = "ASSESSMENT_RESULTS_OFFERING_READ", name = "View offering")
  @GetMapping("/registers/schemeComponents")
  public CampusRegister.Page schemeComponents(@RequestParam Map<String, String> params) {
    return register.schemeComponents(params);
  }

  @RequiresPermission(
      value = "ASSESSMENT_RESULTS_COMPONENT_ROSTER_READ",
      name = "View component roster")
  @GetMapping("/components/{componentId}/roster")
  @RegistrationNumberLookup
  public CampusRegister.SummaryPage componentRoster(
      @PathVariable java.util.UUID componentId, @RequestParam Map<String, String> params) {
    var scoped = new java.util.HashMap<>(params);
    scoped.put("parentId", componentId.toString());
    return register.roster(scoped);
  }
}
