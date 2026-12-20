package zw.ac.uz.emhare.coreidentity.workflow;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.time.Clock;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import zw.ac.uz.emhare.common.persistence.RegisterReader;
import zw.ac.uz.emhare.coreidentity.workflow.domain.model.WorkflowTask;
import zw.ac.uz.emhare.coreidentity.workflow.domain.model.WorkflowTaskStatus;
import zw.ac.uz.emhare.coreidentity.workflow.infrastructure.persistence.WorkflowTaskRepository;

/**
 * @author Tinashe K
 */
class WorkflowTaskRegisterTest {
  private final RegisterReader reader = mock(RegisterReader.class);
  private final WorkflowTaskRepository tasks = mock(WorkflowTaskRepository.class);
  private final WorkflowService workflow = mock(WorkflowService.class);
  private final Clock clock = Clock.systemUTC();
  private final WorkflowTaskRegister register =
      new WorkflowTaskRegister(reader, tasks, workflow, clock);

  @Test
  void scopesMyTasksBeforePagingAndCountsOnlyTheAccessibleQueue() {
    var actor = UUID.randomUUID();
    var params = Map.of("sort", "title", "page", "4", "search", "john", "filter.status", "CLAIMED");
    var page = PageRequest.of(4, 25);
    when(reader.read(
            eq(WorkflowTask.class),
            contains("assignment.academicUnitId"),
            argThat(values -> actor.equals(values.get("userId"))),
            anyMap(),
            contains("r.dueAt"),
            eq(params),
            eq(page)))
        .thenReturn(new PageImpl<>(List.of(), page, 110));
    var group = mock(WorkflowTaskRepository.StatusCount.class);
    when(group.getStatus()).thenReturn(WorkflowTaskStatus.OPEN);
    when(group.getTaskCount()).thenReturn(12L);
    when(tasks.countAccessibleQueue(eq(actor), anyList(), any())).thenReturn(List.of(group));
    var result = register.read(params, actor);
    assertThat(result.totalElements()).isEqualTo(110);
    assertThat(result.counts()).isEqualTo(Map.of(WorkflowTaskStatus.OPEN, 12L));
    verify(workflow).requireActiveUser(actor);
    verify(tasks, never()).countByTaskStatus();
  }

  @Test
  void adminScopeDoesNotRequireAnAssigneeAndSupportsDirectIds() {
    var id = UUID.randomUUID();
    when(reader.read(
            eq(WorkflowTask.class),
            contains("r.id = :id"),
            eq(Map.of("id", id)),
            anyMap(),
            eq("r.createdAt desc"),
            anyMap(),
            any()))
        .thenReturn(new PageImpl<>(List.of()));
    var result = register.read(Map.of("id", id.toString()), null);
    assertThat(result.items()).isEmpty();
    verify(tasks).countByTaskStatus();
    verifyNoInteractions(workflow);
  }
}
