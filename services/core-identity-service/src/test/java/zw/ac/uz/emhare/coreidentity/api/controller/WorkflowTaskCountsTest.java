package zw.ac.uz.emhare.coreidentity.api.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import zw.ac.uz.emhare.common.security.permission.RequiresPermission;
import zw.ac.uz.emhare.coreidentity.workflow.WorkflowService;
import zw.ac.uz.emhare.coreidentity.workflow.domain.model.WorkflowTaskStatus;
import zw.ac.uz.emhare.coreidentity.workflow.infrastructure.persistence.WorkflowTaskRepository;

/**
 * @author Tinashe K
 */
class WorkflowTaskCountsTest {
  private final WorkflowTaskRepository tasks = mock(WorkflowTaskRepository.class);
  private final WorkflowService workflow =
      new WorkflowService(mock(), tasks, mock(), mock(), mock(), mock(), mock(), mock());
  private final WorkflowController controller =
      new WorkflowController(workflow, mock(), mock(), mock(), mock());

  @Test
  void returnsOnlyGroupedCountsWithoutTaskDetailReads() {
    var group = mock(WorkflowTaskRepository.StatusCount.class);
    when(group.getStatus()).thenReturn(WorkflowTaskStatus.OPEN);
    when(group.getTaskCount()).thenReturn(12500L);
    when(tasks.countByTaskStatus()).thenReturn(List.of(group));
    assertThat(controller.taskCounts()).isEqualTo(Map.of(WorkflowTaskStatus.OPEN, 12500L));
    verify(tasks).countByTaskStatus();
    verifyNoMoreInteractions(tasks);
  }

  @Test
  void emptyResultsStayEmptyAndRequireTheExistingManagePermission() throws Exception {
    assertThat(controller.taskCounts()).isEmpty();
    var counts =
        WorkflowController.class.getMethod("taskCounts").getAnnotation(RequiresPermission.class);
    var tasks =
        WorkflowController.class
            .getMethod("listAllTasks", Map.class)
            .getAnnotation(RequiresPermission.class);
    assertThat(counts).isEqualTo(tasks);
    assertThat(counts.value()).isEqualTo("CORE_WORKFLOW_MANAGE");
  }
}
