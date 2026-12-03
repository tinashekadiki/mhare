package zw.ac.uz.emhare.assessmentresults.assessment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static zw.ac.uz.emhare.testsupport.security.WorkflowTestAuthentication.asRealmUser;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import zw.ac.uz.emhare.assessmentresults.assessment.domain.model.AssessmentComponent;
import zw.ac.uz.emhare.assessmentresults.assessment.domain.model.AssessmentEnums.AmendmentStatus;
import zw.ac.uz.emhare.assessmentresults.assessment.domain.model.AssessmentEnums.CaptureMethod;
import zw.ac.uz.emhare.assessmentresults.assessment.domain.model.AssessmentEnums.MarkStatus;
import zw.ac.uz.emhare.assessmentresults.assessment.domain.model.MarkAmendmentRequest;
import zw.ac.uz.emhare.assessmentresults.assessment.domain.model.StudentAssessmentMark;
import zw.ac.uz.emhare.assessmentresults.roster.domain.model.AssessmentRosterEntry;

/**
 * @author Tinashe K
 */
class MarkAmendmentDecisionTest {
  @ParameterizedTest
  @ValueSource(booleans = {true, false})
  void onlyASysadminMayDecideTheirOwnMarkAmendment(boolean approve) {
    var maker = UUID.randomUUID();
    var component = mock(AssessmentComponent.class);
    when(component.getMaximumMark()).thenReturn(BigDecimal.TEN);
    var now = Instant.now();
    var original =
        new StudentAssessmentMark(
            component,
            mock(AssessmentRosterEntry.class),
            BigDecimal.ONE,
            CaptureMethod.MANUAL,
            maker,
            now);
    original.submit(maker, now, 0);
    var request =
        new MarkAmendmentRequest(original, BigDecimal.TEN, "Transcription error", maker, now);
    Runnable decision =
        () -> {
          if (approve) {
            var replacement = request.prepareApprovedReplacement(0, maker, now);
            request.approveWithReplacement(replacement, maker, "Original evidence checked", now);
          } else {
            request.reject(maker, "Original score confirmed", now, 0);
          }
        };
    asRealmUser(
        maker,
        "examiner",
        () -> assertThatThrownBy(decision::run).isInstanceOf(IllegalStateException.class));
    assertThat(original.getStatus()).isEqualTo(MarkStatus.SUBMITTED);
    assertThat(request.getStatus()).isEqualTo(AmendmentStatus.REQUESTED);
    asRealmUser(maker, "system-admin", decision);
    assertThat(request.getSysadminDecisions()).containsEntry("decision", maker);
    assertThat(request.getDecidedByUserId()).isEqualTo(maker);
    assertThat(original.getStatus())
        .isEqualTo(approve ? MarkStatus.SUPERSEDED : MarkStatus.SUBMITTED);
    assertThat(request.getStatus())
        .isEqualTo(approve ? AmendmentStatus.APPROVED : AmendmentStatus.REJECTED);
  }
}
