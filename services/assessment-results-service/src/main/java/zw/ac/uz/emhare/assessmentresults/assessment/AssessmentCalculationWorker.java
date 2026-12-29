package zw.ac.uz.emhare.assessmentresults.assessment;

import jakarta.persistence.*;
import java.math.*;
import java.time.Clock;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import org.slf4j.*;
import org.springframework.scheduling.annotation.*;
import org.springframework.stereotype.Component;
import org.springframework.transaction.*;
import org.springframework.transaction.support.TransactionTemplate;
import zw.ac.uz.emhare.assessmentresults.assessment.domain.model.*;
import zw.ac.uz.emhare.assessmentresults.assessment.domain.model.AssessmentEnums.*;
import zw.ac.uz.emhare.assessmentresults.roster.domain.model.AssessmentRosterEntry;
import zw.ac.uz.emhare.common.support.SupportEvents;

/**
 * Processes a durable run using one consistent snapshot and a bounded persistence context.
 *
 * @author Tinashe K
 */
@Component
@EnableScheduling
public class AssessmentCalculationWorker {

  private static final int BATCH = 100;
  private final EntityManager manager;
  private final GovernedAssessmentService service;
  private final TransactionTemplate snapshot;
  private final Clock clock;

  public AssessmentCalculationWorker(
      EntityManager manager,
      GovernedAssessmentService service,
      PlatformTransactionManager transactions,
      Clock clock) {
    this.manager = manager;
    this.service = service;
    this.clock = clock;
    snapshot = new TransactionTemplate(transactions);
    snapshot.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
  }

  @Scheduled(
      initialDelayString = "${emhare.assessment.worker.initial-delay:2000}",
      fixedDelayString = "${emhare.assessment.worker.interval:2000}")
  public void process() {
    var claimed = new AtomicReference<UUID>();
    try {
      snapshot.executeWithoutResult(
          transaction -> {
            var run =
                (AssessmentCalculationRun)
                    manager
                        .createNativeQuery(
                            "select * from assessment_calculation_runs where status='RUNNING' and"
                                + " deleted_at is null order by initiated_at,id limit 1 for update"
                                + " skip locked",
                            AssessmentCalculationRun.class)
                        .getSingleResultOrNull();
            if (run == null) return;
            claimed.set(run.getId());
            SupportEvents.job("assessment.calculation", run.getId(), "RUNNING", null);
            calculate(run);
            SupportEvents.job("assessment.calculation", run.getId(), "FINISHED", null);
          });
    } catch (RuntimeException failure) {
      if (claimed.get() == null) throw failure;
      SupportEvents.job("assessment.calculation", claimed.get(), "FAILED", failure);
      snapshot.executeWithoutResult(
          transaction -> {
            var run =
                manager.find(
                    AssessmentCalculationRun.class, claimed.get(), LockModeType.PESSIMISTIC_WRITE);
            if (run.getStatus() == CalculationStatus.RUNNING) run.fail(clock.instant());
          });
    }
  }

  private void calculate(AssessmentCalculationRun run) {
    if (run.getAssessmentScheme().getStatus() != SchemeStatus.APPROVED)
      throw new IllegalStateException("The selected scheme has been superseded.");
    var components = service.components(run.getAssessmentScheme().getId());
    UUID module = run.getModuleOffering().getModuleId(),
        period = run.getModuleOffering().getAcademicPeriodId(),
        runId = run.getId();
    int count = 0, complete = 0;
    UUID cursor = null;
    while (true) {
      var query =
          manager
              .createQuery(
                  "from AssessmentRosterEntry r where r.moduleId=:module and"
                      + " r.rosterImport.academicPeriodId=:period and"
                      + " r.eligibilityStatus='ELIGIBLE'"
                      + (cursor == null ? "" : " and r.id>:cursor")
                      + " order by r.id",
                  AssessmentRosterEntry.class)
              .setParameter("module", module)
              .setParameter("period", period)
              .setMaxResults(BATCH);
      if (cursor != null) query.setParameter("cursor", cursor);
      var entries = query.getResultList();
      if (entries.isEmpty()) break;
      var marks =
          manager
              .createQuery(
                  "from StudentAssessmentMark m where"
                      + " m.assessmentComponent.assessmentScheme.id=:scheme and"
                      + " m.status='SUBMITTED' and m.rosterEntry.id in :ids",
                  StudentAssessmentMark.class)
              .setParameter("scheme", run.getAssessmentScheme().getId())
              .setParameter("ids", entries.stream().map(AssessmentRosterEntry::getId).toList())
              .getResultList();
      var index = new HashMap<MarkKey, StudentAssessmentMark>();
      for (var mark : marks) {
        var key = new MarkKey(mark.getRosterEntry().getId(), mark.getAssessmentComponent().getId());
        if (index.put(key, mark) != null)
          throw new IllegalStateException("Duplicate submitted mark.");
      }
      for (var entry : entries) if (persistOutcome(run, entry, components, index)) complete++;
      count += entries.size();
      cursor = entries.getLast().getId();
      manager.flush();
      manager.clear();
      run = manager.find(AssessmentCalculationRun.class, runId);
    }
    run.finish(count, complete, clock.instant());
  }

  private record MarkKey(UUID rosterId, UUID componentId) {}

  private boolean persistOutcome(
      AssessmentCalculationRun run,
      AssessmentRosterEntry entry,
      List<AssessmentComponent> components,
      Map<MarkKey, StudentAssessmentMark> index) {
    var missing = new ArrayList<String>();
    var contributions = new LinkedHashMap<StudentAssessmentMark, BigDecimal>();
    BigDecimal total = BigDecimal.ZERO;
    for (var component : components) {
      var mark = index.get(new MarkKey(entry.getId(), component.getId()));
      if (mark == null) {
        missing.add(component.getCode());
        continue;
      }
      var contribution =
          mark.getScore()
              .divide(component.getMaximumMark(), 10, RoundingMode.HALF_UP)
              .multiply(component.getWeightPercent());
      total = total.add(contribution);
      contributions.put(mark, contribution.setScale(2, RoundingMode.HALF_UP));
    }
    var outcome =
        new AssessmentCalculationOutcome(
            run,
            entry,
            total.setScale(2, RoundingMode.HALF_UP),
            missing.isEmpty() ? null : String.join(", ", missing));
    manager.persist(outcome);
    contributions.forEach(
        (mark, contribution) ->
            manager.persist(
                new AssessmentCalculationComponentEvidence(
                    run, outcome, mark.getAssessmentComponent(), mark, contribution)));
    return outcome.isComplete();
  }
}
