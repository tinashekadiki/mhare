package zw.ac.uz.emhare.assessmentresults.api.controller;

import static org.mockito.Mockito.mock;

import jakarta.persistence.EntityManager;
import java.util.Map;
import org.junit.jupiter.api.Test;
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
import zw.ac.uz.emhare.testsupport.registers.CompactRegisterContract;

/**
 * @author Tinashe K
 */
class CompactRegisterContractTest {
  @Test
  void routesKnownRegisterRecordsToTheirServiceProjection() throws Exception {
    EntityManager manager = mock(EntityManager.class);
    CompactRegisterContract.verify(
        new CompactRegisterController(manager),
        manager,
        "/api/assessment-results/compact-records",
        Map.ofEntries(
            Map.entry("assessment-offerings", AssessmentModuleOffering.class),
            Map.entry("assessment-schemes", AssessmentScheme.class),
            Map.entry("assessment-components", AssessmentComponent.class),
            Map.entry("assessment-roster-entries", AssessmentRosterEntry.class),
            Map.entry("mark-amendments", MarkAmendmentRequest.class),
            Map.entry("grading-schemes", GradingScheme.class),
            Map.entry("grading-bands", GradingBand.class),
            Map.entry("result-batches", ResultBatch.class),
            Map.entry("module-results", ModuleResult.class),
            Map.entry("published-results", PublishedResult.class),
            Map.entry("result-amendments", PublishedResultAmendment.class),
            Map.entry("progression-rule-sets", ProgressionRuleSet.class),
            Map.entry("progression-rule-outcomes", ProgressionRuleOutcome.class),
            Map.entry("progression-decisions", StudentOverallDecision.class)));
  }
}
