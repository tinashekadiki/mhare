package zw.ac.uz.emhare.assessmentresults.progression;

import jakarta.persistence.EntityManager;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import zw.ac.uz.emhare.assessmentresults.progression.domain.model.*;
import zw.ac.uz.emhare.assessmentresults.roster.domain.model.*;
import zw.ac.uz.emhare.common.persistence.CampusRegister;

/**
 * @author Tinashe K
 */
@Service
@Transactional(readOnly = true)
public class ProgressionRegister {
  private final EntityManager manager;
  private final ProgrammeProgressionService service;

  public ProgressionRegister(EntityManager manager, ProgrammeProgressionService service) {
    this.manager = manager;
    this.service = service;
  }

  public CampusRegister.Page rules(Map<String, String> params) {
    return new CampusRegister<ProgressionRuleSet>(
            manager,
            params,
            ProgressionRuleSet.class,
            item -> service.ruleSetView(item, List.of()),
            "r.ruleCode")
        .columns("ruleCode", "ruleName", "status", "ruleVersion")
        .page(false);
  }

  public CampusRegister.Page approvedRules(Map<String, String> params) {
    return new CampusRegister<ProgressionRuleSet>(
            manager,
            params,
            ProgressionRuleSet.class,
            item -> service.ruleSetView(item, List.of()),
            "r.ruleCode")
        .columns("ruleCode", "ruleName", "status", "ruleVersion")
        .scope(
            "rosterId",
            "exists (select 1 from RegistrationRosterImport i where i.id=:rosterId and i.deletedAt"
                + " is null and i.programmeId=r.programmeId and"
                + " i.programmeVersionId=r.programmeVersionId and"
                + " i.programmePeriodNumber=r.programmePeriodNumber)",
            UUID::fromString)
        .lookup("r.status='APPROVED'", "ruleCode", "ruleName", "ruleVersion")
        .page(true);
  }

  public CampusRegister.SummaryPage scopes(Map<String, String> params) {
    return new CampusRegister<RegistrationRosterImport>(
            manager, params, RegistrationRosterImport.class, item -> item, "r.importedAt desc")
        .columns(
            "studentNumber",
            "programmeId",
            "programmeVersionId",
            "academicPeriodCode",
            "programmePeriodNumber")
        .lookup(
            "not exists (select 1 from RegistrationRosterImport i where"
                + " i.programmeVersionId=r.programmeVersionId and"
                + " i.programmePeriodNumber=r.programmePeriodNumber and i.deletedAt is null and"
                + " i.id<r.id)",
            "programmeId",
            "programmeVersionId",
            "programmePeriodNumber")
        .metric("maximumPeriod", "coalesce(max(r.programmePeriodNumber),0)")
        .summaryPage(true);
  }

  public CampusRegister.Page rosters(Map<String, String> params) {
    return new CampusRegister<RegistrationRosterImport>(
            manager, params, RegistrationRosterImport.class, item -> item, "r.importedAt desc")
        .columns(
            "studentNumber",
            "programmeId",
            "programmeVersionId",
            "academicPeriodCode",
            "programmePeriodNumber")
        .period("r.academicPeriodId")
        .lookup(
            "(select count(e) from AssessmentRosterEntry e where e.rosterImport=r and"
                + " e.eligibilityStatus='ELIGIBLE' and e.deletedAt is null)>0 and (select count(e)"
                + " from AssessmentRosterEntry e where e.rosterImport=r and"
                + " e.eligibilityStatus='ELIGIBLE' and e.deletedAt is null)=(select count(p) from"
                + " PublishedResult p where p.moduleResult.rosterEntry.rosterImport=r and"
                + " p.deletedAt is null and not exists (select 1 from PublishedResult n where"
                + " n.studentId=p.studentId and n.moduleId=p.moduleId and"
                + " n.academicPeriodId=p.academicPeriodId and"
                + " n.publicationVersion>p.publicationVersion and n.deletedAt is null))",
            "studentNumber",
            "programmeId",
            "programmeVersionId",
            "academicPeriodCode",
            "programmePeriodNumber")
        .lookupField(
            "eligibleModules",
            "(select count(e) from AssessmentRosterEntry e where e.rosterImport=r and"
                + " e.eligibilityStatus='ELIGIBLE' and e.deletedAt is null)")
        .lookupField(
            "publishedModules",
            "(select count(p) from PublishedResult p where"
                + " p.moduleResult.rosterEntry.rosterImport=r and p.deletedAt is null and not"
                + " exists (select 1 from PublishedResult n where n.studentId=p.studentId and"
                + " n.moduleId=p.moduleId and n.academicPeriodId=p.academicPeriodId and"
                + " n.publicationVersion>p.publicationVersion and n.deletedAt is null))")
        .page(true);
  }

  public CampusRegister.SummaryPage decisions(Map<String, String> params) {
    return new CampusRegister<StudentOverallDecision>(
            manager,
            params,
            StudentOverallDecision.class,
            item -> service.decisionView(item, List.of()),
            "r.calculatedAt desc")
        .columns("studentNumber", "calculatedAt", "status", "decisionLabel", "decisionNumber")
        .period("r.academicPeriodId")
        .metric("calculated", "count(case when r.status='CALCULATED' then 1 end)")
        .metric("reviewed", "count(case when r.status='REVIEWED' then 1 end)")
        .metric("approved", "count(case when r.status='APPROVED' then 1 end)")
        .metric("published", "count(case when r.status='PUBLISHED' then 1 end)")
        .summaryPage(false);
  }

  public CampusRegister.Page decisionResults(Map<String, String> params) {
    if (!params.containsKey("parentId"))
      throw new IllegalArgumentException("Choose a parent record.");
    return new CampusRegister<StudentOverallDecisionResult>(
            manager,
            params,
            StudentOverallDecisionResult.class,
            service::decisionResultView,
            "r.moduleCode")
        .columns("curriculumModuleType", "creditValue", "finalMark", "publicationVersion")
        .scope("parentId", "r.decision.id=:parentId", UUID::fromString)
        .column("moduleCode", "r.moduleCode", "r.moduleName")
        .column("grade", "r.grade", "r.remark")
        .page(false);
  }

  public CampusRegister.Page ruleOutcomes(Map<String, String> params) {
    if (!params.containsKey("parentId"))
      throw new IllegalArgumentException("Choose a parent record.");
    return new CampusRegister<ProgressionRuleOutcome>(
            manager, params, ProgressionRuleOutcome.class, item -> item, "r.priority")
        .columns(
            "priority",
            "decisionCode",
            "decisionLabel",
            "minimumWeightedAverage",
            "minimumPassedCredits",
            "maximumFailedCredits",
            "maximumFailedModules",
            "requireAllCompulsoryPassed",
            "nextProgrammePeriodNumber",
            "fallbackOutcome")
        .scope("parentId", "r.ruleSet.id=:parentId", UUID::fromString)
        .lookup(
            "r.ruleSet.deletedAt is null",
            "priority",
            "decisionCode",
            "decisionLabel",
            "minimumWeightedAverage",
            "minimumPassedCredits",
            "maximumFailedCredits",
            "maximumFailedModules",
            "requireAllCompulsoryPassed",
            "nextProgrammePeriodNumber",
            "fallbackOutcome")
        .page(true);
  }
}
