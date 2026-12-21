package zw.ac.uz.emhare.assessmentresults.assessment;

import jakarta.persistence.EntityManager;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import zw.ac.uz.emhare.assessmentresults.assessment.domain.model.*;
import zw.ac.uz.emhare.assessmentresults.roster.domain.model.*;
import zw.ac.uz.emhare.common.persistence.CampusRegister;

/**
 * @author Tinashe K
 */
@Service
@Transactional(readOnly = true)
public class AssessmentRegister {
  private final EntityManager manager;
  private final GovernedAssessmentService service;

  public AssessmentRegister(EntityManager manager, GovernedAssessmentService service) {
    this.manager = manager;
    this.service = service;
  }

  public CampusRegister.SummaryPage offerings(Map<String, String> params) {
    return new CampusRegister<AssessmentModuleOffering>(
            manager,
            params,
            AssessmentModuleOffering.class,
            service::offeringSummary,
            "r.moduleCode")
        .columns("moduleCode", "moduleName", "academicPeriodCode", "status")
        .period("r.academicPeriodId")
        .metric(
            "approved",
            "count(case when exists (select 1 from AssessmentScheme s where s.moduleOffering=r and"
                + " s.deletedAt is null and s.status='APPROVED') then 1 end)")
        .metric(
            "draft",
            "count(case when exists (select 1 from AssessmentScheme s where s.moduleOffering=r and"
                + " s.deletedAt is null and s.status='DRAFT') then 1 end)")
        .summaryPage(false);
  }

  public CampusRegister.Page approvedOfferings(Map<String, String> params) {
    return new CampusRegister<AssessmentModuleOffering>(
            manager,
            params,
            AssessmentModuleOffering.class,
            service::offeringSummary,
            "r.moduleCode")
        .columns("moduleCode", "moduleName", "academicPeriodCode", "status")
        .period("r.academicPeriodId")
        .lookup(
            "exists (select 1 from AssessmentScheme s where s.moduleOffering=r and s.deletedAt is"
                + " null and s.status='APPROVED')",
            "moduleCode",
            "moduleName",
            "academicPeriodCode")
        .page(true);
  }

  public CampusRegister.Page components(Map<String, String> params) {
    if (!params.containsKey("parentId"))
      throw new IllegalArgumentException("Choose a parent record.");
    return new CampusRegister<AssessmentComponent>(
            manager, params, AssessmentComponent.class, item -> item, "r.sortOrder")
        .columns("name", "code", "componentType")
        .scope("parentId", "r.assessmentScheme.moduleOffering.id=:parentId", UUID::fromString)
        .lookup(
            "r.assessmentScheme.status='APPROVED' and r.assessmentScheme.deletedAt is null",
            "code",
            "name",
            "weightPercent",
            "maximumMark",
            "captureOpensAt",
            "captureClosesAt")
        .page(true);
  }

  public CampusRegister.Page sources(Map<String, String> params) {
    return new CampusRegister<AssessmentRosterEntry>(
            manager, params, AssessmentRosterEntry.class, item -> item, "r.moduleCode")
        .columns("moduleCode", "moduleName")
        .column("academicPeriodCode", "r.rosterImport.academicPeriodCode")
        .period("r.rosterImport.academicPeriodId")
        .lookup(
            "r.eligibilityStatus='ELIGIBLE' and r.rosterImport.deletedAt is null and not exists"
                + " (select 1 from AssessmentModuleOffering o where o.moduleId=r.moduleId and"
                + " o.academicPeriodId=r.rosterImport.academicPeriodId and o.deletedAt is null) and"
                + " not exists (select 1 from AssessmentRosterEntry firstEntry where"
                + " firstEntry.moduleId=r.moduleId and"
                + " firstEntry.rosterImport.academicPeriodId=r.rosterImport.academicPeriodId and"
                + " firstEntry.deletedAt is null and firstEntry.eligibilityStatus='ELIGIBLE' and"
                + " firstEntry.rosterImport.deletedAt is null and firstEntry.id<r.id)",
            "moduleId",
            "moduleCode",
            "moduleName")
        .lookupField("academicPeriodCode", "r.rosterImport.academicPeriodCode")
        .lookupField("academicPeriodId", "r.rosterImport.academicPeriodId")
        .lookupField(
            "eligibleStudentCount",
            "(select count(e) from AssessmentRosterEntry e where e.moduleId=r.moduleId and"
                + " e.rosterImport.academicPeriodId=r.rosterImport.academicPeriodId and e.deletedAt"
                + " is null and e.eligibilityStatus='ELIGIBLE')")
        .page(true);
  }

  public CampusRegister.SummaryPage roster(Map<String, String> params) {
    if (!params.containsKey("parentId"))
      throw new IllegalArgumentException("Choose a parent record.");
    return new CampusRegister<AssessmentRosterEntry>(
            manager,
            params,
            AssessmentRosterEntry.class,
            item -> item,
            "r.rosterImport.studentNumber")
        .columns()
        .join(
            "join AssessmentComponent c on c.assessmentScheme.moduleOffering.moduleId=r.moduleId"
                + " and c.assessmentScheme.moduleOffering.academicPeriodId=r.rosterImport.academicPeriodId"
                + " left join StudentAssessmentMark m on m.assessmentComponent=c and"
                + " m.rosterEntry=r and m.deletedAt is null and m.status in"
                + " ('CAPTURED','SUBMITTED')")
        .scope("parentId", "c.id=:parentId", UUID::fromString)
        .restrict("r.eligibilityStatus='ELIGIBLE' and c.deletedAt is null")
        .column("studentNumber", "r.rosterImport.studentNumber")
        .column("revisionNumber", "m.revisionNumber")
        .column("score", "m.score")
        .column("status", "m.status")
        .lookup("1=1")
        .lookupField("rosterEntryId", "r.id")
        .lookupField("studentNumber", "r.rosterImport.studentNumber")
        .lookupField("studentName", "r.rosterImport.studentNumber")
        .lookupField("markId", "m.id")
        .lookupField("revisionNumber", "m.revisionNumber")
        .lookupField("score", "m.score")
        .lookupField("status", "m.status")
        .lookupField("markVersion", "coalesce(m.version,0)")
        .metric("submitted", "count(case when m.status='SUBMITTED' then 1 end)")
        .metric("captured", "count(case when m.status='CAPTURED' then 1 end)")
        .summaryPage(true);
  }

  public CampusRegister.SummaryPage amendments(Map<String, String> params) {
    return new CampusRegister<MarkAmendmentRequest>(
            manager,
            params,
            MarkAmendmentRequest.class,
            service::amendmentSummary,
            "r.requestedAt desc")
        .columns("requestedAt", "reason", "status", "proposedScore")
        .metric("requested", "count(case when r.status='REQUESTED' then 1 end)")
        .metric("approved", "count(case when r.status='APPROVED' then 1 end)")
        .summaryPage(false);
  }

  public CampusRegister.Page calculations(Map<String, String> params) {
    return new CampusRegister<AssessmentCalculationRun>(
            manager, params, AssessmentCalculationRun.class, item -> item, "r.initiatedAt desc")
        .columns("completeResultCount", "initiatedAt")
        .period("r.moduleOffering.academicPeriodId")
        .column("moduleCode", "r.moduleOffering.moduleCode", "r.moduleOffering.moduleName")
        .lookup(
            "r.status='COMPLETED' and r.incompleteResultCount=0 and exists (select 1 from"
                + " AssessmentCalculationComponentEvidence e where e.calculationRun=r and"
                + " e.deletedAt is null) and not exists (select 1 from ResultBatch b where"
                + " b.calculationRun=r and b.deletedAt is null)",
            "completeResultCount",
            "initiatedAt")
        .lookupField("moduleCode", "r.moduleOffering.moduleCode")
        .lookupField("academicPeriodCode", "r.moduleOffering.academicPeriodCode")
        .page(true);
  }

  public CampusRegister.Page schemes(Map<String, String> params) {
    if (!params.containsKey("parentId"))
      throw new IllegalArgumentException("Choose a parent record.");
    return new CampusRegister<AssessmentScheme>(
            manager, params, AssessmentScheme.class, item -> item, "r.schemeVersion desc")
        .columns("schemeVersion", "name", "status")
        .scope("parentId", "r.moduleOffering.id=:parentId", UUID::fromString)
        .lookup("r.moduleOffering.deletedAt is null", "schemeVersion", "name", "status")
        .page(true);
  }

  public CampusRegister.Page schemeComponents(Map<String, String> params) {
    if (!params.containsKey("parentId"))
      throw new IllegalArgumentException("Choose a parent record.");
    return new CampusRegister<AssessmentComponent>(
            manager, params, AssessmentComponent.class, item -> item, "r.sortOrder")
        .columns("sortOrder", "name", "code", "componentType", "maximumMark", "weightPercent")
        .scope("parentId", "r.assessmentScheme.id=:parentId", UUID::fromString)
        .lookup(
            "r.assessmentScheme.deletedAt is null",
            "sortOrder",
            "name",
            "code",
            "componentType",
            "maximumMark",
            "weightPercent")
        .page(true);
  }
}
