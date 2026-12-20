package zw.ac.uz.emhare.assessmentresults.assessment;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.prepost.PreAuthorize;
import zw.ac.uz.emhare.assessmentresults.assessment.api.controller.AssessmentDashboardController;
import zw.ac.uz.emhare.common.security.permission.DeclaresPermissions;

/**
 * @author Tinashe K
 */
class AssessmentDashboardTest {
  private final EntityManager manager = mock(EntityManager.class);
  private final AssessmentDashboardController controller =
      new AssessmentDashboardController(new AssessmentDashboard(manager));

  @Test
  void readsOnlyCountsFromCurrentRowsAndPreservesAllBatchStatuses() {
    Query totals = mock(Query.class);
    Query statuses = mock(Query.class);
    when(manager.createNativeQuery(contains("student_overall_decisions"))).thenReturn(totals);
    when(manager.createNativeQuery(contains("group by status"))).thenReturn(statuses);
    when(totals.getSingleResult()).thenReturn(new Object[] {11L, 12L, 13L, 14L, 15L, 16L});
    when(statuses.getResultList())
        .thenReturn(List.of(new Object[] {"SUBMITTED", 2L}, new Object[] {"PUBLISHED", 3L}));
    var snapshot = controller.overview();
    assertThat(snapshot.activeOfferings()).isEqualTo(11);
    assertThat(snapshot.approvedSchemes()).isEqualTo(12);
    assertThat(snapshot.publishedResults()).isEqualTo(13);
    assertThat(snapshot.publishedProgression()).isEqualTo(14);
    assertThat(snapshot.requestedAmendments()).isEqualTo(15);
    assertThat(snapshot.pendingProgression()).isEqualTo(16);
    assertThat(snapshot.batchStatuses()).isEqualTo(Map.of("SUBMITTED", 2L, "PUBLISHED", 3L));
    verify(manager)
        .createNativeQuery(
            argThat(
                sql ->
                    sql.contains("module_results")
                        && sql.contains("b.status = 'PUBLISHED'")
                        && sql.contains("o.deleted_at is null")
                        && sql.contains("s.deleted_at is null")));
    verify(manager)
        .createNativeQuery(
            argThat(sql -> sql.contains("group by status") && sql.contains("deleted_at is null")));
    verifyNoMoreInteractions(manager);
  }

  @Test
  void keepsAllFourExistingReadPermissions() throws Exception {
    var method = AssessmentDashboardController.class.getMethod("overview");
    var policy = method.getAnnotation(PreAuthorize.class).value();
    var permissions = method.getAnnotation(DeclaresPermissions.class);
    assertThat(permissions.existingOnly()).isTrue();
    assertThat(permissions.value())
        .containsExactlyInAnyOrder(
            "ASSESSMENT_RESULTS_OFFERING_READ",
            "ASSESSMENT_RESULTS_AMENDMENT_READ",
            "ASSESSMENT_RESULTS_BATCH_READ",
            "ASSESSMENT_RESULTS_DECISION_READ");
    for (var permission : permissions.value())
      assertThat(policy).contains("hasAuthority('PERM_" + permission + "')");
    assertThat(policy.split(" and ")).hasSize(4);
  }
}
