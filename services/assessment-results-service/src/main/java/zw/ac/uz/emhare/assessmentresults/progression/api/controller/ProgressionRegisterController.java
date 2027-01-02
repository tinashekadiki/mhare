package zw.ac.uz.emhare.assessmentresults.progression.api.controller;

import java.util.Map;
import org.springframework.web.bind.annotation.*;
import zw.ac.uz.emhare.assessmentresults.progression.ProgressionRegister;
import zw.ac.uz.emhare.common.persistence.CampusRegister;
import zw.ac.uz.emhare.common.security.RegistrationNumberLookup;
import zw.ac.uz.emhare.common.security.permission.PermissionGroup;
import zw.ac.uz.emhare.common.security.permission.RequiresPermission;

/**
 * @author Tinashe K
 */
@RestController
@PermissionGroup(code = "ASSESSMENT_RESULTS_PROGRESSION", name = "Programme progression")
@RequestMapping("/api/results/progression")
public class ProgressionRegisterController {
  private final ProgressionRegister register;

  public ProgressionRegisterController(ProgressionRegister register) {
    this.register = register;
  }

  @RequiresPermission(value = "ASSESSMENT_RESULTS_RULE_SET_READ", name = "View rule set")
  @GetMapping({"/registers/rules", "/rule-sets"})
  public CampusRegister.Page rules(@RequestParam Map<String, String> params) {
    return register.rules(params);
  }

  @RequiresPermission(value = "ASSESSMENT_RESULTS_RULE_SET_READ", name = "View rule set")
  @GetMapping("/lookups/approvedRules")
  public CampusRegister.Page approvedRules(@RequestParam Map<String, String> params) {
    return register.approvedRules(params);
  }

  @RequiresPermission(value = "ASSESSMENT_RESULTS_ROSTER_READ", name = "View roster")
  @GetMapping("/lookups/scopes")
  @RegistrationNumberLookup
  public CampusRegister.SummaryPage scopes(@RequestParam Map<String, String> params) {
    return register.scopes(params);
  }

  @RequiresPermission(value = "ASSESSMENT_RESULTS_ROSTER_READ", name = "View roster")
  @GetMapping({"/lookups/rosters", "/rosters"})
  @RegistrationNumberLookup
  public CampusRegister.Page rosters(@RequestParam Map<String, String> params) {
    return register.rosters(params);
  }

  @RequiresPermission(value = "ASSESSMENT_RESULTS_DECISION_READ", name = "View decision")
  @GetMapping({"/registers/decisions", "/decisions"})
  @RegistrationNumberLookup
  public CampusRegister.SummaryPage decisions(@RequestParam Map<String, String> params) {
    return register.decisions(params);
  }

  @RequiresPermission(value = "ASSESSMENT_RESULTS_DECISION_READ", name = "View decision")
  @GetMapping("/registers/decisionResults")
  public CampusRegister.Page decisionResults(@RequestParam Map<String, String> params) {
    return register.decisionResults(params);
  }

  @RequiresPermission(value = "ASSESSMENT_RESULTS_RULE_SET_READ", name = "View rule set")
  @GetMapping("/registers/ruleOutcomes")
  public CampusRegister.Page ruleOutcomes(@RequestParam Map<String, String> params) {
    return register.ruleOutcomes(params);
  }
}
