package zw.ac.uz.emhare.coreidentity.workflow;

import java.time.Clock;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import zw.ac.uz.emhare.common.persistence.RegisterReader;
import zw.ac.uz.emhare.coreidentity.CoreRegisterPage;
import zw.ac.uz.emhare.coreidentity.workflow.domain.model.WorkflowTask;
import zw.ac.uz.emhare.coreidentity.workflow.domain.model.WorkflowTaskStatus;
import zw.ac.uz.emhare.coreidentity.workflow.infrastructure.persistence.WorkflowTaskRepository;

/**
 * @author Tinashe K
 */
@Service
@Transactional(readOnly = true)
public class WorkflowTaskRegister {
  private static final List<WorkflowTaskStatus> ACTIONABLE =
      List.of(WorkflowTaskStatus.OPEN, WorkflowTaskStatus.CLAIMED);
  private static final Map<String, List<String>> COLUMNS =
      Map.of(
          "taskReference",
          List.of("r.taskReference", "w.workflowCode"),
          "title",
          List.of("r.title", "r.description"),
          "subjectReference",
          List.of("w.subjectReference"),
          "assignedTo",
          List.of("coalesce(u.displayName,assigned.name)"),
          "scopeLabel",
          List.of(
              "case when r.academicUnitId is null then 'Institution-wide' else 'Academic unit' end",
              "r.academicUnitId"),
          "dueAt",
          List.of("r.dueAt"),
          "status",
          List.of("r.status"));
  private final RegisterReader reader;
  private final WorkflowTaskRepository tasks;
  private final WorkflowService workflow;
  private final Clock clock;

  public WorkflowTaskRegister(
      RegisterReader reader, WorkflowTaskRepository tasks, WorkflowService workflow, Clock clock) {
    this.reader = reader;
    this.tasks = tasks;
    this.workflow = workflow;
    this.clock = clock;
  }

  public TaskPage read(Map<String, String> params, UUID actor) {
    var page = CoreRegisterPage.request(params);
    var now = clock.instant();
    var bindings = new HashMap<String, Object>();
    String scope =
        "from WorkflowTask r join r.workflowInstance w left join r.assignedUser u left join"
            + " r.assignedRole assigned ";
    if (actor == null) scope += "where r.deletedAt is null";
    else {
      workflow.requireActiveUser(actor);
      scope += WorkflowTaskRepository.ACCESSIBLE.replace("task.", "r.");
      bindings.put("userId", actor);
      bindings.put("statuses", ACTIONABLE);
      bindings.put("asOf", now);
    }
    if (params.containsKey("id")) {
      scope += " and r.id = :id";
      bindings.put("id", UUID.fromString(params.get("id")));
    }
    var rows =
        reader.read(
            WorkflowTask.class,
            scope,
            bindings,
            COLUMNS,
            actor == null
                ? "r.createdAt desc"
                : "case when r.dueAt is null then 1 else 0 end, r.dueAt, r.createdAt",
            params,
            page);
    var counts = new EnumMap<WorkflowTaskStatus, Long>(WorkflowTaskStatus.class);
    for (var row :
        actor == null
            ? tasks.countByTaskStatus()
            : tasks.countAccessibleQueue(actor, ACTIONABLE, now)) {
      counts.put(row.getStatus(), row.getTaskCount());
    }
    var items =
        rows.map(
            task ->
                params.containsKey("id")
                    ? workflow.taskSummary(task.getId())
                    : WorkflowTaskSummary.from(task, List.of()));
    return new TaskPage(items.getContent(), rows.getTotalElements(), counts);
  }

  public record TaskPage(
      List<WorkflowTaskSummary> items, long totalElements, Map<WorkflowTaskStatus, Long> counts) {}
}
