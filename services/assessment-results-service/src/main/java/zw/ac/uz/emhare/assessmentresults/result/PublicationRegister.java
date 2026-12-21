package zw.ac.uz.emhare.assessmentresults.result;

import jakarta.persistence.EntityManager;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import zw.ac.uz.emhare.assessmentresults.result.domain.model.*;
import zw.ac.uz.emhare.assessmentresults.roster.domain.model.*;
import zw.ac.uz.emhare.common.persistence.CampusRegister;

/**
 * @author Tinashe K
 */
@Service
@Transactional(readOnly = true)
public class PublicationRegister {
  private final EntityManager manager;
  private final ResultPublicationService service;

  public PublicationRegister(EntityManager manager, ResultPublicationService service) {
    this.manager = manager;
    this.service = service;
  }

  public CampusRegister.Page grading(Map<String, String> params) {
    return new CampusRegister<GradingScheme>(
            manager,
            params,
            GradingScheme.class,
            item -> service.gradingView(item, List.of()),
            "r.code")
        .columns("code", "name", "schemeVersion", "status")
        .page(false);
  }

  public CampusRegister.Page approvedGrading(Map<String, String> params) {
    return new CampusRegister<GradingScheme>(
            manager,
            params,
            GradingScheme.class,
            item -> service.gradingView(item, List.of()),
            "r.code")
        .columns("code", "name", "schemeVersion", "status")
        .lookup("r.status='APPROVED'", "code", "name", "schemeVersion")
        .page(true);
  }

  public CampusRegister.SummaryPage batches(Map<String, String> params) {
    return new CampusRegister<ResultBatch>(
            manager,
            params,
            ResultBatch.class,
            item ->
                service.batchView(
                    item,
                    manager
                        .createQuery(
                            "select count(m) from ModuleResult m where m.resultBatch=:batch and"
                                + " m.deletedAt is null",
                            Long.class)
                        .setParameter("batch", item)
                        .getSingleResult()
                        .intValue(),
                    List.of()),
            "r.createdAt desc")
        .columns("batchNumber", "status", "createdAt")
        .period("r.moduleOffering.academicPeriodId")
        .column("moduleCode", "r.moduleOffering.moduleCode", "r.moduleOffering.moduleName")
        .metric("submitted", "count(case when r.status='SUBMITTED' then 1 end)")
        .metric("moderated", "count(case when r.status='MODERATED' then 1 end)")
        .metric("approved", "count(case when r.status='APPROVED' then 1 end)")
        .metric("published", "count(case when r.status='PUBLISHED' then 1 end)")
        .summaryPage(false);
  }

  public CampusRegister.Page batchResults(Map<String, String> params) {
    if (!params.containsKey("parentId"))
      throw new IllegalArgumentException("Choose a parent record.");
    return new CampusRegister<ModuleResult>(
            manager,
            params,
            ModuleResult.class,
            item -> item,
            "r.rosterEntry.rosterImport.studentNumber")
        .columns("courseworkMark", "examinationMark", "finalMark", "grade", "remark")
        .scope("parentId", "r.resultBatch.id=:parentId", UUID::fromString)
        .column("studentNumber", "r.rosterEntry.rosterImport.studentNumber")
        .lookup("1=1", "courseworkMark", "examinationMark", "finalMark", "grade", "remark")
        .lookupField("studentNumber", "r.rosterEntry.rosterImport.studentNumber")
        .page(true);
  }

  public CampusRegister.Page correctionSources(UUID resultId, Map<String, String> params) {
    var scoped = new HashMap<>(params);
    scoped.put("originalResultId", resultId.toString());
    return new CampusRegister<ModuleResult>(
            manager,
            scoped,
            ModuleResult.class,
            service::correctionSourceView,
            "r.resultBatch.approvedAt desc")
        .columns("grade", "remark", "finalMark")
        .column("batchNumber", "r.resultBatch.batchNumber")
        .scope(
            "originalResultId",
            """
exists (select 1 from PublishedResult p
        where p.id=:originalResultId and p.deletedAt is null
          and p.studentId=r.rosterEntry.rosterImport.studentId
          and p.moduleId=r.resultBatch.moduleOffering.moduleId
          and p.academicPeriodId=r.resultBatch.moduleOffering.academicPeriodId
          and (p.finalMark<>r.finalMark or p.grade<>r.grade or p.remark<>r.remark)
          and not exists (select 1 from PublishedResult n
                          where n.studentId=p.studentId and n.moduleId=p.moduleId
                            and n.academicPeriodId=p.academicPeriodId and n.deletedAt is null
                            and n.publicationVersion>p.publicationVersion))
""",
            UUID::fromString)
        .lookup(
            "r.resultBatch.status='APPROVED' and r.resultBatch.deletedAt is null",
            "finalMark",
            "grade",
            "remark")
        .lookupField("batchNumber", "r.resultBatch.batchNumber")
        .page(true);
  }

  public CampusRegister.Page gradingBands(Map<String, String> params) {
    if (!params.containsKey("parentId"))
      throw new IllegalArgumentException("Choose a parent record.");
    return new CampusRegister<GradingBand>(
            manager, params, GradingBand.class, item -> item, "r.sortOrder")
        .columns("sortOrder", "grade", "minimumMark", "maximumMark", "remark", "passing")
        .scope("parentId", "r.gradingScheme.id=:parentId", UUID::fromString)
        .lookup(
            "r.gradingScheme.deletedAt is null",
            "sortOrder",
            "grade",
            "minimumMark",
            "maximumMark",
            "remark",
            "passing")
        .page(true);
  }
}
