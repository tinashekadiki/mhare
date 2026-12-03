package zw.ac.uz.emhare.assessmentresults.result;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static zw.ac.uz.emhare.testsupport.security.WorkflowTestAuthentication.asRealmUser;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import zw.ac.uz.emhare.assessmentresults.assessment.domain.model.AssessmentCalculationRun;
import zw.ac.uz.emhare.assessmentresults.result.domain.model.GradingScheme;
import zw.ac.uz.emhare.assessmentresults.result.domain.model.ResultBatch;

/**
 * @author Tinashe K
 */
class ResultBatchMakerCheckerTest {
  @Test
  void onlyASysadminMayApproveABatchTheySubmittedAfterIndependentModeration() {
    var maker = UUID.randomUUID();
    var batch =
        new ResultBatch(mock(AssessmentCalculationRun.class), mock(GradingScheme.class), "BATCH-1");
    var now = Instant.now();
    batch.submit(maker, "Marks complete", now, 0);
    batch.moderate(UUID.randomUUID(), "Reviewed marking evidence", now, 0);
    asRealmUser(
        maker,
        "examiner",
        () ->
            assertThatThrownBy(() -> batch.approve(maker, "Submitted evidence", now, 0))
                .isInstanceOf(IllegalStateException.class));
    asRealmUser(maker, "system-admin", () -> batch.approve(maker, "Submitted evidence", now, 0));
    assertThat(batch.getStatus()).isEqualTo(ResultBatch.Status.APPROVED);
    assertThat(batch.getSysadminDecisions()).containsEntry("approval", maker);
  }
}
