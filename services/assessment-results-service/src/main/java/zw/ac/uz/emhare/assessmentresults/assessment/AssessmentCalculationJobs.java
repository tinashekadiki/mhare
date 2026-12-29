package zw.ac.uz.emhare.assessmentresults.assessment;

import jakarta.persistence.*;
import java.time.Clock;
import java.time.Instant;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import zw.ac.uz.emhare.assessmentresults.assessment.api.model.AssessmentResponses.CalculationRunSummary;
import zw.ac.uz.emhare.assessmentresults.assessment.domain.model.*;
import zw.ac.uz.emhare.assessmentresults.assessment.domain.model.AssessmentEnums.CalculationStatus;
import zw.ac.uz.emhare.common.persistence.CampusRegister;
import zw.ac.uz.emhare.common.persistence.RegisterQuery;
import zw.ac.uz.emhare.common.support.SupportEvents;

/**
 * @author Tinashe K
 */
@Service
@Transactional(readOnly = true)
public class AssessmentCalculationJobs {
  private final EntityManager manager;
  private final GovernedAssessmentService service;
  private final Clock clock;

  public AssessmentCalculationJobs(
      EntityManager manager, GovernedAssessmentService service, Clock clock) {
    this.manager = manager;
    this.service = service;
    this.clock = clock;
  }

  @Transactional
  public CalculationRunSummary enqueue(UUID offeringId, UUID actor) {
    var offering =
        manager.find(AssessmentModuleOffering.class, offeringId, LockModeType.PESSIMISTIC_WRITE);
    if (offering == null) throw new IllegalArgumentException("Offering not found.");
    var existing =
        manager
            .createQuery(
                "from AssessmentCalculationRun r where r.moduleOffering.id=:offering and"
                    + " r.initiatedByUserId=:actor and r.status='RUNNING'",
                AssessmentCalculationRun.class)
            .setParameter("offering", offeringId)
            .setParameter("actor", actor)
            .setMaxResults(1)
            .getSingleResultOrNull();
    if (existing != null) return summary(existing);
    var scheme =
        manager
            .createQuery(
                "from AssessmentScheme s where s.moduleOffering.id=:offering and"
                    + " s.status='APPROVED'",
                AssessmentScheme.class)
            .setParameter("offering", offeringId)
            .getSingleResultOrNull();
    if (scheme == null)
      throw new IllegalStateException(
          "An approved assessment scheme is required before calculation.");
    var components = service.components(scheme.getId());
    GovernedAssessmentService.validateApprovedScheme(components);
    Map<String, Object> snapshot =
        Map.of(
            "schemeVersion",
            scheme.getSchemeVersion(),
            "components",
            components.stream()
                .map(
                    component ->
                        Map.of(
                            "code",
                            component.getCode(),
                            "weightPercent",
                            component.getWeightPercent(),
                            "maximumMark",
                            component.getMaximumMark()))
                .toList());
    var run = AssessmentCalculationRun.pending(offering, scheme, snapshot, actor, clock.instant());
    manager.persist(run);
    SupportEvents.job("assessment.calculation", run.getId(), "QUEUED", null);
    return summary(run);
  }

  public record Task(
      UUID id,
      UUID moduleOfferingId,
      String moduleCode,
      String moduleName,
      String academicPeriodCode,
      CalculationStatus status,
      Instant initiatedAt,
      Instant completedAt,
      int rosterCount,
      int completeResultCount,
      int incompleteResultCount) {}

  public record TaskPage(List<Task> items, long totalElements, long activeCount) {}

  private record TaskCounts(long matching, long active) {}

  /** Project the task fields directly, leaving per-run publication evidence to the detail view. */
  public TaskPage taskHistory(UUID actor, int page, int size, String search) {
    var paging = RegisterQuery.page(page, size);
    String owned =
        " from AssessmentCalculationRun r join r.moduleOffering m where r.initiatedByUserId=:actor";
    String matching =
        "(:search = '%%' or lower(concat(m.moduleCode,' ',m.moduleName,' ',m.academicPeriodCode,'"
            + " ', m.academicPeriodName,' ',cast(r.status as string))) like :search escape '!')";
    String pattern = RegisterQuery.pattern(search.strip(), false);
    var counts =
        manager
            .createQuery(
                "select count(r) filter (where "
                    + matching
                    + "), count(r) filter (where r.status='RUNNING')"
                    + owned,
                TaskCounts.class)
            .setParameter("actor", actor)
            .setParameter("search", pattern)
            .getSingleResult();
    var items =
        manager
            .createQuery(
                "select"
                    + " r.id,m.id,m.moduleCode,m.moduleName,m.academicPeriodCode,r.status,r.initiatedAt,"
                    + " r.completedAt,r.rosterCount,r.completeResultCount,r.incompleteResultCount"
                    + owned
                    + " and "
                    + matching
                    + " order by r.initiatedAt desc,r.id desc",
                Task.class)
            .setParameter("actor", actor)
            .setParameter("search", pattern)
            .setFirstResult((int) paging.getOffset())
            .setMaxResults(paging.getPageSize())
            .getResultList();
    return new TaskPage(items, counts.matching(), counts.active());
  }

  public CampusRegister.Page history(UUID actor, Map<String, String> params) {
    var scoped = new HashMap<>(params);
    scoped.put("actor", actor.toString());
    return new CampusRegister<>(
            manager, scoped, AssessmentCalculationRun.class, this::summary, "r.initiatedAt desc")
        .scope("actor", "r.initiatedByUserId=:actor", UUID::fromString)
        .scope("offeringId", "r.moduleOffering.id=:offeringId", UUID::fromString)
        .columns(
            "status", "initiatedAt", "rosterCount", "completeResultCount", "incompleteResultCount")
        .page(false);
  }

  public CalculationRunSummary details(UUID runId, UUID actor) {
    var run = manager.find(AssessmentCalculationRun.class, runId);
    if (run == null || !run.getInitiatedByUserId().equals(actor))
      throw new IllegalArgumentException("Calculation not found.");
    return summary(run);
  }

  public CampusRegister.Page outcomes(UUID runId, UUID actor, Map<String, String> params) {
    details(runId, actor);
    var scoped = new HashMap<>(params);
    scoped.put("runId", runId.toString());
    return new CampusRegister<>(
            manager,
            scoped,
            AssessmentCalculationOutcome.class,
            item -> item,
            "r.rosterEntry.rosterImport.studentNumber")
        .scope("runId", "r.calculationRun.id=:runId", UUID::fromString)
        .columns("weightedTotal", "missingComponentCodes")
        .column("studentNumber", "r.rosterEntry.rosterImport.studentNumber")
        .column(
            "complete",
            "case when r.complete=true then 'Complete' else concat('Missing"
                + " ',r.missingComponentCodes) end")
        .lookup(
            "r.calculationRun.status='COMPLETED'",
            "weightedTotal",
            "missingComponentCodes",
            "complete")
        .lookupField("studentNumber", "r.rosterEntry.rosterImport.studentNumber")
        .lookupField("rosterEntryId", "r.rosterEntry.id")
        .page(true);
  }

  private CalculationRunSummary summary(AssessmentCalculationRun run) {
    boolean evidence =
        run.getStatus() == CalculationStatus.COMPLETED
            && run.getIncompleteResultCount() == 0
            && run.getRosterCount() > 0
            && !manager
                .createQuery(
                    "select e.id from AssessmentCalculationComponentEvidence e where"
                        + " e.calculationRun.id=:id",
                    UUID.class)
                .setParameter("id", run.getId())
                .setMaxResults(1)
                .getResultList()
                .isEmpty();
    return new CalculationRunSummary(
        run.getId(),
        run.getModuleOffering().getId(),
        run.getAssessmentScheme().getId(),
        run.getRosterCount(),
        run.getCompleteResultCount(),
        run.getIncompleteResultCount(),
        run.getStatus(),
        run.getInitiatedAt(),
        evidence,
        List.of());
  }
}
