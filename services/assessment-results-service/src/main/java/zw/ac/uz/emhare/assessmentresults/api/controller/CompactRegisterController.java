package zw.ac.uz.emhare.assessmentresults.api.controller;

import static zw.ac.uz.emhare.common.persistence.CompactRecord.field;

import jakarta.persistence.EntityManager;
import java.util.Map;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import zw.ac.uz.emhare.assessmentresults.assessment.domain.model.AssessmentComponent;
import zw.ac.uz.emhare.assessmentresults.assessment.domain.model.AssessmentModuleOffering;
import zw.ac.uz.emhare.assessmentresults.assessment.domain.model.AssessmentScheme;
import zw.ac.uz.emhare.assessmentresults.assessment.domain.model.MarkAmendmentRequest;
import zw.ac.uz.emhare.assessmentresults.progression.domain.model.ProgressionRuleOutcome;
import zw.ac.uz.emhare.assessmentresults.progression.domain.model.ProgressionRuleSet;
import zw.ac.uz.emhare.assessmentresults.progression.domain.model.StudentOverallDecision;
import zw.ac.uz.emhare.assessmentresults.result.domain.model.GradingBand;
import zw.ac.uz.emhare.assessmentresults.result.domain.model.GradingScheme;
import zw.ac.uz.emhare.assessmentresults.result.domain.model.ModuleResult;
import zw.ac.uz.emhare.assessmentresults.result.domain.model.PublishedResult;
import zw.ac.uz.emhare.assessmentresults.result.domain.model.PublishedResultAmendment;
import zw.ac.uz.emhare.assessmentresults.result.domain.model.ResultBatch;
import zw.ac.uz.emhare.assessmentresults.roster.domain.model.AssessmentRosterEntry;
import zw.ac.uz.emhare.common.persistence.CompactRecord;
import zw.ac.uz.emhare.common.security.permission.DeclaresPermissions;

/** Details and recorded revisions for the service's administrative registers. @author Tinashe K */
@RestController
@Transactional(readOnly = true)
@RequestMapping("/api/assessment-results/compact-records")
public class CompactRegisterController {
  private static final Map<String, CompactRecord> RECORDS =
      Map.ofEntries(
          Map.entry(
              "assessment-offerings",
              CompactRecord.of(
                  AssessmentModuleOffering.class,
                  "Assessment offering",
                  field("Module name", AssessmentModuleOffering::getModuleName),
                  field("Module code", AssessmentModuleOffering::getModuleCode),
                  field("Status", AssessmentModuleOffering::getStatus),
                  field("Academic period code", AssessmentModuleOffering::getAcademicPeriodCode),
                  field("Academic period name", AssessmentModuleOffering::getAcademicPeriodName))),
          Map.entry(
              "assessment-schemes",
              CompactRecord.of(
                  AssessmentScheme.class,
                  "Assessment scheme",
                  field("Name", AssessmentScheme::getName),
                  field("Status", AssessmentScheme::getStatus),
                  field("Scheme version", AssessmentScheme::getSchemeVersion),
                  field("Approved at", AssessmentScheme::getApprovedAt))),
          Map.entry(
              "assessment-components",
              CompactRecord.of(
                  AssessmentComponent.class,
                  "Assessment component",
                  field("Name", AssessmentComponent::getName),
                  field("Code", AssessmentComponent::getCode),
                  field("Sort order", AssessmentComponent::getSortOrder),
                  field("Component type", AssessmentComponent::getComponentType),
                  field("Weight percent", AssessmentComponent::getWeightPercent),
                  field("Maximum mark", AssessmentComponent::getMaximumMark),
                  field("Capture opens at", AssessmentComponent::getCaptureOpensAt),
                  field("Capture closes at", AssessmentComponent::getCaptureClosesAt))),
          Map.entry(
              "assessment-roster-entries",
              CompactRecord.of(
                  AssessmentRosterEntry.class,
                  "Assessment roster entry",
                  field("Module name", AssessmentRosterEntry::getModuleName),
                  field("Module code", AssessmentRosterEntry::getModuleCode),
                  field("Curriculum module type", AssessmentRosterEntry::getCurriculumModuleType),
                  field("Credit value", AssessmentRosterEntry::getCreditValue),
                  field("Minimum mark required", AssessmentRosterEntry::getMinimumMarkRequired),
                  field("Eligibility status", AssessmentRosterEntry::getEligibilityStatus))),
          Map.entry(
              "mark-amendments",
              CompactRecord.of(
                  MarkAmendmentRequest.class,
                  "Mark amendment",
                  field("Status", MarkAmendmentRequest::getStatus),
                  field("Proposed score", MarkAmendmentRequest::getProposedScore),
                  field("Requested at", MarkAmendmentRequest::getRequestedAt),
                  field("Decided at", MarkAmendmentRequest::getDecidedAt))),
          Map.entry(
              "grading-schemes",
              CompactRecord.of(
                  GradingScheme.class,
                  "Grading scheme",
                  field("Name", GradingScheme::getName),
                  field("Code", GradingScheme::getCode),
                  field("Status", GradingScheme::getStatus),
                  field("Scheme version", GradingScheme::getSchemeVersion),
                  field("Approved at", GradingScheme::getApprovedAt))),
          Map.entry(
              "grading-bands",
              CompactRecord.of(
                  GradingBand.class,
                  "Grading band",
                  field("Sort order", GradingBand::getSortOrder),
                  field("Minimum mark", GradingBand::getMinimumMark),
                  field("Maximum mark", GradingBand::getMaximumMark),
                  field("Grade", GradingBand::getGrade),
                  field("Remark", GradingBand::getRemark),
                  field("Passing", GradingBand::isPassing))),
          Map.entry(
              "result-batches",
              CompactRecord.of(
                  ResultBatch.class,
                  "Result batch",
                  field("Status", ResultBatch::getStatus),
                  field("Batch number", ResultBatch::getBatchNumber),
                  field("Submitted at", ResultBatch::getSubmittedAt),
                  field("Moderated at", ResultBatch::getModeratedAt),
                  field("Approved at", ResultBatch::getApprovedAt),
                  field("Published at", ResultBatch::getPublishedAt))),
          Map.entry(
              "module-results",
              CompactRecord.of(
                  ModuleResult.class,
                  "Module result",
                  field("Coursework mark", ModuleResult::getCourseworkMark),
                  field("Examination mark", ModuleResult::getExaminationMark),
                  field("Final mark", ModuleResult::getFinalMark),
                  field("Grade", ModuleResult::getGrade),
                  field("Remark", ModuleResult::getRemark),
                  field("Result status", ModuleResult::getResultStatus))),
          Map.entry(
              "published-results",
              CompactRecord.of(
                  PublishedResult.class,
                  "Published result",
                  field("Student number", PublishedResult::getStudentNumber),
                  field("Module name", PublishedResult::getModuleName),
                  field("Module code", PublishedResult::getModuleCode),
                  field("Academic period code", PublishedResult::getAcademicPeriodCode),
                  field("Final mark", PublishedResult::getFinalMark),
                  field("Grade", PublishedResult::getGrade),
                  field("Remark", PublishedResult::getRemark),
                  field("Published at", PublishedResult::getPublishedAt),
                  field("Publication version", PublishedResult::getPublicationVersion))),
          Map.entry(
              "result-amendments",
              CompactRecord.of(
                  PublishedResultAmendment.class,
                  "Published result amendment",
                  field("Status", PublishedResultAmendment::getStatus),
                  field("Amendment number", PublishedResultAmendment::getAmendmentNumber),
                  field("Proposed final mark", PublishedResultAmendment::getProposedFinalMark),
                  field("Proposed grade", PublishedResultAmendment::getProposedGrade),
                  field("Proposed remark", PublishedResultAmendment::getProposedRemark),
                  field("Requested at", PublishedResultAmendment::getRequestedAt),
                  field("Reviewed at", PublishedResultAmendment::getReviewedAt),
                  field("Approved at", PublishedResultAmendment::getApprovedAt),
                  field("Applied at", PublishedResultAmendment::getAppliedAt),
                  field("Rejected at", PublishedResultAmendment::getRejectedAt))),
          Map.entry(
              "progression-rule-sets",
              CompactRecord.of(
                  ProgressionRuleSet.class,
                  "Progression rule set",
                  field("Status", ProgressionRuleSet::getStatus),
                  field("Rule code", ProgressionRuleSet::getRuleCode),
                  field("Rule name", ProgressionRuleSet::getRuleName),
                  field("Programme period number", ProgressionRuleSet::getProgrammePeriodNumber),
                  field("Rule version", ProgressionRuleSet::getRuleVersion),
                  field("Approved at", ProgressionRuleSet::getApprovedAt))),
          Map.entry(
              "progression-rule-outcomes",
              CompactRecord.of(
                  ProgressionRuleOutcome.class,
                  "Progression rule outcome",
                  field("Priority", ProgressionRuleOutcome::getPriority),
                  field("Decision code", ProgressionRuleOutcome::getDecisionCode),
                  field("Decision label", ProgressionRuleOutcome::getDecisionLabel),
                  field(
                      "Minimum weighted average",
                      ProgressionRuleOutcome::getMinimumWeightedAverage),
                  field("Minimum passed credits", ProgressionRuleOutcome::getMinimumPassedCredits),
                  field("Maximum failed credits", ProgressionRuleOutcome::getMaximumFailedCredits),
                  field("Maximum failed modules", ProgressionRuleOutcome::getMaximumFailedModules),
                  field(
                      "Require all compulsory passed",
                      ProgressionRuleOutcome::isRequireAllCompulsoryPassed),
                  field(
                      "Next programme period number",
                      ProgressionRuleOutcome::getNextProgrammePeriodNumber),
                  field("Fallback outcome", ProgressionRuleOutcome::isFallbackOutcome))),
          Map.entry(
              "progression-decisions",
              CompactRecord.of(
                  StudentOverallDecision.class,
                  "Progression decision",
                  field("Student number", StudentOverallDecision::getStudentNumber),
                  field("Status", StudentOverallDecision::getStatus),
                  field("Decision number", StudentOverallDecision::getDecisionNumber),
                  field("Decision version", StudentOverallDecision::getDecisionVersion),
                  field("Academic period code", StudentOverallDecision::getAcademicPeriodCode),
                  field(
                      "Programme period number", StudentOverallDecision::getProgrammePeriodNumber),
                  field("Decision code", StudentOverallDecision::getDecisionCode),
                  field("Decision label", StudentOverallDecision::getDecisionLabel),
                  field(
                      "Next programme period number",
                      StudentOverallDecision::getNextProgrammePeriodNumber),
                  field("Attempted credits", StudentOverallDecision::getAttemptedCredits))));

  private final EntityManager entityManager;

  public CompactRegisterController(EntityManager entityManager) {
    this.entityManager = entityManager;
  }

  @PreAuthorize("hasAnyAuthority('PERM_ASSESSMENT_RESULTS_OFFERING_READ')")
  @DeclaresPermissions(
      existingOnly = true,
      value = {"ASSESSMENT_RESULTS_OFFERING_READ"})
  @GetMapping("/{kind:assessment-offerings|assessment-schemes|assessment-components}/{id}")
  public CompactRecord.Result readAssessmentOfferings(
      @PathVariable String kind,
      @PathVariable UUID id,
      @RequestParam(defaultValue = "false") boolean audit) {
    return RECORDS.get(kind).read(entityManager, id, audit);
  }

  @PreAuthorize("hasAnyAuthority('PERM_ASSESSMENT_RESULTS_COMPONENT_ROSTER_READ')")
  @DeclaresPermissions(
      existingOnly = true,
      value = {"ASSESSMENT_RESULTS_COMPONENT_ROSTER_READ"})
  @GetMapping("/{kind:assessment-roster-entries}/{id}")
  public CompactRecord.Result readAssessmentRosterEntries(
      @PathVariable String kind,
      @PathVariable UUID id,
      @RequestParam(defaultValue = "false") boolean audit) {
    return RECORDS.get(kind).read(entityManager, id, audit);
  }

  @PreAuthorize("hasAnyAuthority('PERM_ASSESSMENT_RESULTS_AMENDMENT_READ')")
  @DeclaresPermissions(
      existingOnly = true,
      value = {"ASSESSMENT_RESULTS_AMENDMENT_READ"})
  @GetMapping("/{kind:mark-amendments|result-amendments}/{id}")
  public CompactRecord.Result readMarkAmendments(
      @PathVariable String kind,
      @PathVariable UUID id,
      @RequestParam(defaultValue = "false") boolean audit) {
    return RECORDS.get(kind).read(entityManager, id, audit);
  }

  @PreAuthorize("hasAnyAuthority('PERM_ASSESSMENT_RESULTS_GRADING_READ')")
  @DeclaresPermissions(
      existingOnly = true,
      value = {"ASSESSMENT_RESULTS_GRADING_READ"})
  @GetMapping("/{kind:grading-schemes|grading-bands}/{id}")
  public CompactRecord.Result readGradingSchemes(
      @PathVariable String kind,
      @PathVariable UUID id,
      @RequestParam(defaultValue = "false") boolean audit) {
    return RECORDS.get(kind).read(entityManager, id, audit);
  }

  @PreAuthorize("hasAnyAuthority('PERM_ASSESSMENT_RESULTS_BATCH_READ')")
  @DeclaresPermissions(
      existingOnly = true,
      value = {"ASSESSMENT_RESULTS_BATCH_READ"})
  @GetMapping("/{kind:result-batches|module-results}/{id}")
  public CompactRecord.Result readResultBatches(
      @PathVariable String kind,
      @PathVariable UUID id,
      @RequestParam(defaultValue = "false") boolean audit) {
    return RECORDS.get(kind).read(entityManager, id, audit);
  }

  @PreAuthorize("hasAnyAuthority('PERM_ASSESSMENT_RESULTS_PUBLISHED_RESULT_READ')")
  @DeclaresPermissions(
      existingOnly = true,
      value = {"ASSESSMENT_RESULTS_PUBLISHED_RESULT_READ"})
  @GetMapping("/{kind:published-results}/{id}")
  public CompactRecord.Result readPublishedResults(
      @PathVariable String kind,
      @PathVariable UUID id,
      @RequestParam(defaultValue = "false") boolean audit) {
    return RECORDS.get(kind).read(entityManager, id, audit);
  }

  @PreAuthorize("hasAnyAuthority('PERM_ASSESSMENT_RESULTS_RULE_SET_READ')")
  @DeclaresPermissions(
      existingOnly = true,
      value = {"ASSESSMENT_RESULTS_RULE_SET_READ"})
  @GetMapping("/{kind:progression-rule-sets|progression-rule-outcomes}/{id}")
  public CompactRecord.Result readProgressionRuleSets(
      @PathVariable String kind,
      @PathVariable UUID id,
      @RequestParam(defaultValue = "false") boolean audit) {
    return RECORDS.get(kind).read(entityManager, id, audit);
  }

  @PreAuthorize("hasAnyAuthority('PERM_ASSESSMENT_RESULTS_DECISION_READ')")
  @DeclaresPermissions(
      existingOnly = true,
      value = {"ASSESSMENT_RESULTS_DECISION_READ"})
  @GetMapping("/{kind:progression-decisions}/{id}")
  public CompactRecord.Result readProgressionDecisions(
      @PathVariable String kind,
      @PathVariable UUID id,
      @RequestParam(defaultValue = "false") boolean audit) {
    return RECORDS.get(kind).read(entityManager, id, audit);
  }
}
