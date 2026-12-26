package zw.ac.uz.emhare.assessmentresults.result.api.model;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

/**
 * @author Tinashe K
 */
class ResultBatchAuditTest {

  @Test
  void submittingDoesNotAuthoriseModerationApprovalOrPublication() {
    var submit = new ResultRequests.BatchTransition(3, null);
    assertEquals(
        new ResultRequests.Decision(3, "Automatic: Results submitted for moderation."),
        submit.decisionFor("submit"));
    assertThrows(IllegalArgumentException.class, () -> submit.decisionFor("moderate"));
    assertThrows(
        IllegalArgumentException.class,
        () -> new ResultRequests.BatchTransition(3, " ").decisionFor("publish"));
    assertEquals(
        new ResultRequests.Decision(3, "Board minute 42"),
        new ResultRequests.BatchTransition(3, " Board minute 42 ").decisionFor("approve"));
  }
}
