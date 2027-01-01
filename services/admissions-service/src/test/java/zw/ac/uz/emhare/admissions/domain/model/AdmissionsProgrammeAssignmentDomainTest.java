package zw.ac.uz.emhare.admissions.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import java.time.Instant;
import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.BeanUtils;
import org.springframework.test.util.ReflectionTestUtils;

/** Stage and supersession rules for ADR-0034 programme assignment. @author Tinashe K */
class AdmissionsProgrammeAssignmentDomainTest {
  private static final Set<ApplicationStatus> ASSIGNABLE =
      EnumSet.of(
          ApplicationStatus.SUBMITTED,
          ApplicationStatus.PAYMENT_PENDING,
          ApplicationStatus.UNDER_REVIEW,
          ApplicationStatus.INCOMPLETE,
          ApplicationStatus.ELIGIBLE,
          ApplicationStatus.NOT_ELIGIBLE,
          ApplicationStatus.UNDER_ACADEMIC_REVIEW,
          ApplicationStatus.REJECTED);
  private static final Set<ApplicationStatus> REVIEW_READY =
      EnumSet.of(
          ApplicationStatus.UNDER_REVIEW,
          ApplicationStatus.ELIGIBLE,
          ApplicationStatus.NOT_ELIGIBLE,
          ApplicationStatus.UNDER_ACADEMIC_REVIEW,
          ApplicationStatus.REJECTED);

  @ParameterizedTest
  @EnumSource(ApplicationStatus.class)
  void assignmentIsAllowedOnlyBeforeAnAdmissionDecision(ApplicationStatus status) {
    Application application = application(status, Instant.now(), false);

    assertThat(application.permitsProgrammeAssignment()).isEqualTo(ASSIGNABLE.contains(status));
  }

  @ParameterizedTest
  @EnumSource(ApplicationStatus.class)
  void verifiedPaidApplicationsOpenAssignedReviewFromPostVerificationStages(
      ApplicationStatus status) {
    Application application = application(status, Instant.now(), false);

    assertThat(application.readyForAssignedProgrammeReview())
        .isEqualTo(REVIEW_READY.contains(status));
  }

  @Test
  void unverifiedOrUnpaidApplicationsWaitForVerificationBeforeReview() {
    assertThat(
            application(ApplicationStatus.UNDER_REVIEW, null, false)
                .readyForAssignedProgrammeReview())
        .isFalse();
    Application unpaid = application(ApplicationStatus.REJECTED, Instant.now(), true);
    assertThat(unpaid.readyForAssignedProgrammeReview()).isFalse();
    assertThatThrownBy(() -> unpaid.enterAssignedProgrammeReview("Assigned"))
        .isInstanceOf(IllegalStateException.class);
  }

  @Test
  void rejectedApplicationReentersFacultySelectionForAnAssignedProgramme() {
    Application application = application(ApplicationStatus.REJECTED, Instant.now(), false);

    application.enterAssignedProgrammeReview("Faculty selection opened.");

    assertThat(application.getStatus()).isEqualTo(ApplicationStatus.UNDER_ACADEMIC_REVIEW);
    assertThat(application.getStatusReason()).isEqualTo("Faculty selection opened.");
  }

  @ParameterizedTest
  @EnumSource(ProgrammeChoiceStatus.class)
  void admissionClosesEveryUndecidedProgrammeAndLeavesDecidedOnesAlone(
      ProgrammeChoiceStatus status) {
    ApplicationProgrammeChoice choice = choice(status);
    boolean undecided =
        EnumSet.of(
                ProgrammeChoiceStatus.PENDING,
                ProgrammeChoiceStatus.ELIGIBLE,
                ProgrammeChoiceStatus.CONDITIONALLY_ELIGIBLE,
                ProgrammeChoiceStatus.INELIGIBLE,
                ProgrammeChoiceStatus.REQUIRES_REVIEW,
                ProgrammeChoiceStatus.UNDER_ACADEMIC_REVIEW)
            .contains(status);

    assertThat(choice.isUndecided()).isEqualTo(undecided);
    choice.closeAfterHigherRankAdmission("Closed");
    assertThat(choice.getChoiceStatus())
        .isEqualTo(undecided ? ProgrammeChoiceStatus.REJECTED : status);
  }

  @ParameterizedTest
  @EnumSource(ProgrammeChoiceStatus.class)
  void onlyARejectedProgrammeCanBeReopenedByReversal(ProgrammeChoiceStatus status) {
    ApplicationProgrammeChoice choice = choice(status);
    ReflectionTestUtils.setField(choice, "decisionReason", "Rejected earlier");

    if (status == ProgrammeChoiceStatus.REJECTED) {
      choice.reopenAfterRejectionReversal("Senate approved the appeal.");
      assertThat(choice.getChoiceStatus()).isEqualTo(ProgrammeChoiceStatus.UNDER_ACADEMIC_REVIEW);
      assertThat(choice.getDecisionReason()).isNull();
      assertThat(choice.getEvaluationSummary())
          .isEqualTo("Rejection reversed: Senate approved the appeal.");
    } else {
      assertThatThrownBy(() -> choice.reopenAfterRejectionReversal("Appeal"))
          .isInstanceOf(IllegalStateException.class);
      assertThat(choice.getChoiceStatus()).isEqualTo(status);
    }
  }

  @Test
  void assignedChoiceStartsPendingAsAnAdmissionsReassignment() {
    ApplicationProgrammeChoice assigned =
        ApplicationProgrammeChoice.admissionsReassignment(mock(Application.class), snapshot(), 4);

    assertThat(assigned.getChoiceSource()).isEqualTo(ProgrammeChoiceSource.ADMISSIONS_REASSIGNMENT);
    assertThat(assigned.getChoiceStatus()).isEqualTo(ProgrammeChoiceStatus.PENDING);
    assertThat(assigned.getChoiceRank()).isEqualTo(4);
  }

  private static Application application(
      ApplicationStatus status, Instant verifiedAt, boolean unpaidFeeRequired) {
    Application application = BeanUtils.instantiateClass(Application.class);
    ReflectionTestUtils.setField(application, "status", status);
    ReflectionTestUtils.setField(application, "verifiedAt", verifiedAt);
    ReflectionTestUtils.setField(application, "paymentRequired", unpaidFeeRequired);
    return application;
  }

  private static ApplicationProgrammeChoice choice(ProgrammeChoiceStatus status) {
    ApplicationProgrammeChoice choice =
        new ApplicationProgrammeChoice(mock(Application.class), snapshot(), 1);
    ReflectionTestUtils.setField(choice, "choiceStatus", status);
    return choice;
  }

  private static ProgrammeSelectionSnapshot snapshot() {
    return new ProgrammeSelectionSnapshot(
        UUID.randomUUID(),
        UUID.randomUUID(),
        "BSCIT",
        "Bachelor of Science in IT",
        "Bachelor of Science Honours Degree",
        UUID.randomUUID(),
        "Department of Computing",
        "2027.1");
  }
}
