package zw.ac.uz.emhare.assessmentresults.result.api.controller;

import java.util.Map;
import java.util.UUID;
import org.springframework.web.bind.annotation.*;
import zw.ac.uz.emhare.assessmentresults.result.PublicationRegister;
import zw.ac.uz.emhare.common.persistence.CampusRegister;
import zw.ac.uz.emhare.common.security.RegistrationNumberLookup;
import zw.ac.uz.emhare.common.security.permission.PermissionGroup;
import zw.ac.uz.emhare.common.security.permission.RequiresPermission;

/**
 * @author Tinashe K
 */
@RestController
@PermissionGroup(code = "ASSESSMENT_RESULTS_PUBLICATION", name = "Result publication")
@RequestMapping("/api/results")
public class PublicationRegisterController {
  private final PublicationRegister register;

  public PublicationRegisterController(PublicationRegister register) {
    this.register = register;
  }

  @RequiresPermission(value = "ASSESSMENT_RESULTS_GRADING_READ", name = "View grading")
  @GetMapping({"/registers/grading", "/grading-schemes"})
  public CampusRegister.Page grading(@RequestParam Map<String, String> params) {
    return register.grading(params);
  }

  @RequiresPermission(value = "ASSESSMENT_RESULTS_GRADING_READ", name = "View grading")
  @GetMapping("/lookups/approvedGrading")
  public CampusRegister.Page approvedGrading(@RequestParam Map<String, String> params) {
    return register.approvedGrading(params);
  }

  @RequiresPermission(value = "ASSESSMENT_RESULTS_BATCH_READ", name = "View batch")
  @GetMapping({"/registers/batches", "/batches"})
  public CampusRegister.SummaryPage batches(@RequestParam Map<String, String> params) {
    return register.batches(params);
  }

  @RequiresPermission(value = "ASSESSMENT_RESULTS_BATCH_READ", name = "View batch")
  @GetMapping("/registers/batchResults")
  @RegistrationNumberLookup
  public CampusRegister.Page batchResults(@RequestParam Map<String, String> params) {
    return register.batchResults(params);
  }

  @RequiresPermission(
      value = "ASSESSMENT_RESULTS_CORRECTION_SOURCE_READ",
      name = "View correction source")
  @GetMapping("/published-results/{id}/correction-sources")
  public CampusRegister.Page correctionSources(
      @PathVariable UUID id, @RequestParam Map<String, String> params) {
    return register.correctionSources(id, params);
  }

  @RequiresPermission(value = "ASSESSMENT_RESULTS_GRADING_READ", name = "View grading")
  @GetMapping("/registers/gradingBands")
  public CampusRegister.Page gradingBands(@RequestParam Map<String, String> params) {
    return register.gradingBands(params);
  }
}
