package zw.ac.uz.emhare.assessmentresults.progression.api.controller;

import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import zw.ac.uz.emhare.assessmentresults.progression.*;
import zw.ac.uz.emhare.assessmentresults.progression.api.model.*;
import zw.ac.uz.emhare.assessmentresults.progression.api.model.ProgressionRequests.CalculateDecision;
import zw.ac.uz.emhare.assessmentresults.progression.api.model.ProgressionRequests.CreateRuleSet;
import zw.ac.uz.emhare.assessmentresults.progression.api.model.ProgressionRequests.WorkflowDecision;
import zw.ac.uz.emhare.assessmentresults.progression.api.model.ProgressionResponses.DecisionSummary;
import zw.ac.uz.emhare.assessmentresults.progression.api.model.ProgressionResponses.RosterSummary;
import zw.ac.uz.emhare.assessmentresults.progression.api.model.ProgressionResponses.RuleSetSummary;
import zw.ac.uz.emhare.common.security.EmhareCurrentUserResolver;
import zw.ac.uz.emhare.common.security.permission.PermissionGroup;
import zw.ac.uz.emhare.common.security.permission.PermissionRisk;
import zw.ac.uz.emhare.common.security.permission.RequiresPermission;

/**
 * @author Tinashe K
 */
@RestController
@PermissionGroup(code = "ASSESSMENT_RESULTS_PROGRESSION", name = "Programme progression")
@RequestMapping("/api/results/progression")
public class ProgrammeProgressionController {

  private final ProgrammeProgressionService progressionService;
  private final EmhareCurrentUserResolver currentUserResolver;

  public ProgrammeProgressionController(
      ProgrammeProgressionService progressionService,
      EmhareCurrentUserResolver currentUserResolver) {
    this.progressionService = progressionService;
    this.currentUserResolver = currentUserResolver;
  }

  @RequiresPermission(value = "ASSESSMENT_RESULTS_RULE_SET_READ", name = "View rule set")
  @GetMapping("/rule-sets")
  public List<RuleSetSummary> ruleSets() {
    return progressionService.ruleSets();
  }

  @RequiresPermission(
      value = "ASSESSMENT_RESULTS_RULE_SET_CREATE",
      name = "Create rule set",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/rule-sets")
  public RuleSetSummary createRuleSet(@Valid @RequestBody CreateRuleSet request) {
    return progressionService.createRuleSet(request);
  }

  @RequiresPermission(
      value = "ASSESSMENT_RESULTS_RULE_SET_APPROVE",
      name = "Approve rule set",
      risk = PermissionRisk.CRITICAL)
  @PostMapping("/rule-sets/{id}/approve")
  public RuleSetSummary approveRuleSet(
      Authentication authentication,
      @PathVariable UUID id,
      @Valid @RequestBody WorkflowDecision request) {
    return progressionService.approveRuleSet(id, request, actor(authentication));
  }

  @RequiresPermission(value = "ASSESSMENT_RESULTS_ROSTER_READ", name = "View roster")
  @GetMapping("/rosters")
  public List<RosterSummary> rosters() {
    return progressionService.rosters();
  }

  @RequiresPermission(value = "ASSESSMENT_RESULTS_DECISION_READ", name = "View decision")
  @GetMapping("/decisions")
  public List<DecisionSummary> decisions() {
    return progressionService.decisions();
  }

  @RequiresPermission(
      value = "ASSESSMENT_RESULTS_PROGRAMME_PROGRESSION_CALCULATE",
      name = "Calculate programme progression",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/decisions")
  public DecisionSummary calculate(
      Authentication authentication, @Valid @RequestBody CalculateDecision request) {
    return progressionService.calculate(request, actor(authentication));
  }

  @RequiresPermission(
      value = "ASSESSMENT_RESULTS_DECISION_DECIDE",
      name = "Decide on decision",
      risk = PermissionRisk.CRITICAL)
  @PostMapping("/decisions/{id}/{action:review|approve|publish|reject}")
  public DecisionSummary moveDecision(
      Authentication authentication,
      @PathVariable UUID id,
      @PathVariable String action,
      @Valid @RequestBody WorkflowDecision request) {
    return progressionService.moveDecision(id, action, request, actor(authentication));
  }

  private UUID actor(Authentication authentication) {
    return currentUserResolver
        .fromAuthentication(authentication)
        .orElseThrow(() -> new IllegalStateException("Authenticated user is required."))
        .auditUserId();
  }
}
