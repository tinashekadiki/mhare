package zw.ac.uz.emhare.admissions.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

/** Application ownership, state transitions and intake snapshot invariants. @author Tinashe K */
class ApplicationWorkflowInvariantTest {
  private static final Instant NOW = Instant.parse("2026-08-12T08:00:00Z");
  private static final LocalDate START = LocalDate.of(2026, 1, 1);
  private static final LocalDate END = LocalDate.of(2026, 12, 31);
  private final UUID owner = UUID.randomUUID();
  private final UUID actor = UUID.randomUUID();
  private final Applicant applicant =
      new Applicant(owner, "A000001", "LOCAL", "Tariro", "Moyo", "applicant@example.test");
  private final ApplicationType type =
      new ApplicationType("UNDERGRAD", "Undergraduate", false, false);

  @Test
  void withdrawalPreservesTheOriginalRequestAndRecordsOneStaffDecision() {
    var draft = application(false);
    assertThat(draft.requestWithdrawal(owner, "Unable to attend this intake", NOW)).isTrue();
    assertThat(draft.requestWithdrawal(owner, "Unable to attend this intake", NOW.plusSeconds(45)))
        .isFalse();
    assertThatThrownBy(() -> draft.requestWithdrawal(owner, "Changed reason supplied later", NOW))
        .isInstanceOf(IllegalStateException.class);
    assertThat(draft.getStatus()).isEqualTo(ApplicationStatus.DRAFT);
    assertThat(
            draft.recordWithdrawal(
                actor, "Signed applicant instruction received", NOW.plusSeconds(100)))
        .isTrue();
    assertThat(draft.getStatus()).isEqualTo(ApplicationStatus.WITHDRAWN);
    assertThat(
            draft.recordWithdrawal(
                actor, "Signed applicant instruction received", NOW.plusSeconds(120)))
        .isFalse();
    assertThat(draft.getWithdrawalRequestedAt()).isEqualTo(NOW);
    assertThatThrownBy(() -> draft.recordWithdrawal(owner, "Different authority", NOW))
        .isInstanceOf(IllegalStateException.class);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "id",
        "code",
        "blankCode",
        "name",
        "blankName",
        "start",
        "end",
        "inverted",
        "choices"
      })
  void bothIntakeConstructorsRejectIncompleteOrInvalidAcademicSetupSnapshots(String invalid) {
    UUID id = invalid.equals("id") ? null : UUID.randomUUID();
    String code = invalid.equals("code") ? null : invalid.equals("blankCode") ? " " : "AUG26";
    String name =
        invalid.equals("name") ? null : invalid.equals("blankName") ? " " : "August intake";
    LocalDate start = invalid.equals("start") ? null : START;
    LocalDate end =
        invalid.equals("end") ? null : invalid.equals("inverted") ? START.minusDays(1) : END;
    int choices = invalid.equals("choices") ? 0 : 3;
    assertThatThrownBy(
            () ->
                new Application(
                    id, code, name, start, end, choices, applicant, type, "APP-1", false))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("intake snapshot");
    assertThatThrownBy(
            () ->
                new Application(
                    id,
                    code,
                    name,
                    start,
                    end,
                    choices,
                    applicant,
                    type,
                    "APP-1",
                    ApplicationFeePolicySnapshot.feeFree("No application charge", actor, NOW)))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("intake snapshot");
  }

  @Test
  void explicitFeePolicyCannotBeOmittedWhenUsingSnapshotConstructor() {
    assertThatThrownBy(
            () ->
                new Application(
                    UUID.randomUUID(),
                    "AUG26",
                    "August intake",
                    START,
                    END,
                    3,
                    applicant,
                    type,
                    "APP-1",
                    null))
        .isInstanceOf(NullPointerException.class)
        .hasMessageContaining("fee-policy snapshot");
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "review",
        "evaluate",
        "academicReview",
        "decide",
        "continue",
        "reject",
        "offer",
        "respond",
        "reopen",
        "convert",
        "return"
      })
  void draftCannotSkipAnyControlledWorkflowStage(String operation) {
    Application application = application(false);
    assertThatThrownBy(
            () -> {
              switch (operation) {
                case "review" -> application.moveToUnderReview(actor, "Ready");
                case "evaluate" -> application.applyEvaluationOutcome(true, true, "Eligible");
                case "academicReview" -> application.enterAcademicReview("Review");
                case "decide" -> application.recordChoiceDecision(DecisionOutcome.ADMIT, "Admit");
                case "continue" -> application.continueAfterChoiceRejection("Next choice");
                case "reject" -> application.rejectAfterAllChoices("No eligible choices");
                case "offer" -> application.markOffered("Offer");
                case "respond" ->
                    application.recordOfferResponse(OfferResponseType.ACCEPTED, "Accept");
                case "reopen" -> application.reopenAfterOfferClosed("Expired offer");
                case "convert" -> application.markConverted("Student created");
                default -> application.returnToDraft("Correct identity evidence");
              }
            })
        .isInstanceOf(IllegalStateException.class);
    assertThat(application.getStatus()).isEqualTo(ApplicationStatus.DRAFT);
  }

  @Test
  void submittedApplicationCannotSubmitAgainOrChangeItsDeclarationAndCompleteness() {
    Application application = application(false);
    application.acceptDeclaration(owner, "V1", NOW);
    application.recordSectionCompleteness(true);
    application.submit("Submitted");
    assertThatThrownBy(() -> application.submit("Duplicate"))
        .isInstanceOf(IllegalStateException.class);
    assertThatThrownBy(() -> application.acceptDeclaration(owner, "V2", NOW))
        .isInstanceOf(IllegalStateException.class);
    application.recordSectionCompleteness(false);
    application.invalidateDeclaration();
    assertThat(application.isSectionsComplete()).isTrue();
    assertThat(application.isDeclarationAccepted()).isTrue();
    assertThat(application.getDeclarationVersion()).isEqualTo("V1");
    assertThat(application.canSubmit()).isFalse();
  }

  @ParameterizedTest
  @ValueSource(strings = {"owner", "version", "blankVersion", "time"})
  void declarationRequiresTheApplicationOwnerVersionAndAcceptanceTime(String invalid) {
    Application application = application(false);
    assertThatThrownBy(
            () ->
                application.acceptDeclaration(
                    invalid.equals("owner") ? actor : owner,
                    invalid.equals("version") ? null : invalid.equals("blankVersion") ? " " : "V1",
                    invalid.equals("time") ? null : NOW))
        .isInstanceOf(IllegalArgumentException.class);
    assertThat(application.isDeclarationAccepted()).isFalse();
    assertThat(application.canSubmit()).isFalse();
  }

  @Test
  void changingProfessionalEvidenceInvalidatesDraftDeclarationAndSubmissionReadiness() {
    Application application = application(false);
    application.acceptDeclaration(owner, " V1 ", NOW);
    application.recordSectionCompleteness(true);
    assertThat(application.canSubmit()).isTrue();
    application.recordProfessionalAchievementsDeclaredNone(true);
    assertThat(application.isProfessionalAchievementsDeclaredNone()).isTrue();
    assertThat(application.isDeclarationAccepted()).isFalse();
    assertThat(application.getDeclarationVersion()).isNull();
    assertThat(application.canSubmit()).isFalse();
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void returnForCorrectionClearsReviewPointsAndDeclarationButRetainsPaymentEvidence(
      boolean underReview) {
    Application application = application(true);
    application.confirmPayment(NOW);
    application.acceptDeclaration(owner, "V1", NOW);
    application.recordSectionCompleteness(true);
    application.submit("Submitted");
    if (underReview) application.moveToUnderReview(actor, "Verified");
    application.recordCalculatedPoints(new BigDecimal("12"), NOW);
    application.returnToDraft(" Correct identity evidence ");
    assertThat(application.getStatus()).isEqualTo(ApplicationStatus.DRAFT);
    assertThat(application.getStatusReason()).isEqualTo("Correct identity evidence");
    assertThat(application.getCalculatedTotalPoints()).isNull();
    assertThat(application.getPointsCalculatedAt()).isNull();
    assertThat(application.isDeclarationAccepted()).isFalse();
    assertThat(application.canSubmit()).isFalse();
    assertThat(application.getPaymentConfirmedAt()).isEqualTo(NOW);
  }

  @ParameterizedTest
  @NullAndEmptySource
  @ValueSource(strings = {" ", "Too short"})
  void returningForCorrectionRequiresMeaningfulReason(String reason) {
    Application application = application(false);
    application.submit("Submitted");
    assertThatThrownBy(() -> application.returnToDraft(reason))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("10 characters");
    assertThat(application.getStatus()).isEqualTo(ApplicationStatus.SUBMITTED);
  }

  @ParameterizedTest
  @ValueSource(strings = {"points", "time"})
  void calculatedPointsRequireValueAndEvidenceTime(String missing) {
    Application application = application(false);
    assertThatThrownBy(
            () ->
                application.recordCalculatedPoints(
                    missing.equals("points") ? null : BigDecimal.TEN,
                    missing.equals("time") ? null : NOW))
        .isInstanceOf(IllegalArgumentException.class);
    assertThat(application.getCalculatedTotalPoints()).isNull();
  }

  @Test
  void feeFreeApplicationRejectsSpuriousPaymentAndWaiverCommands() {
    Application application = application(false);
    assertThatThrownBy(() -> application.confirmPayment(NOW))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("does not require");
    assertThatThrownBy(() -> application.overridePayment(actor, "Exemption"))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("does not require");
    assertThat(application.canEnterReview()).isTrue();
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void requiredFeeBlocksReviewUntilConfirmedOrWaived(boolean waive) {
    Application application = application(true);
    application.submit("Submitted");
    assertThatThrownBy(() -> application.moveToUnderReview(actor, "Premature review"))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("confirmed or waived");
    assertThat(application.getStatus()).isEqualTo(ApplicationStatus.SUBMITTED);
    if (waive) {
      application.overridePayment(actor, " Authorised exemption ");
      assertThatThrownBy(() -> application.overridePayment(actor, "Duplicate"))
          .isInstanceOf(IllegalStateException.class)
          .hasMessageContaining("already been waived");
      assertThat(application.getPaymentOverrideReason()).isEqualTo("Authorised exemption");
    } else {
      assertThat(application.confirmPayment(NOW)).isTrue();
      assertThat(application.confirmPayment(NOW.plusSeconds(1))).isFalse();
      assertThat(application.getPaymentConfirmedAt()).isEqualTo(NOW);
    }
    application.moveToUnderReview(actor, "Financially cleared");
    assertThat(application.getStatus()).isEqualTo(ApplicationStatus.UNDER_REVIEW);
    assertThat(application.getStatusReason()).isEqualTo("Financially cleared");
  }

  @ParameterizedTest
  @NullAndEmptySource
  @ValueSource(strings = {" "})
  void paymentWaiverRequiresRecordedReason(String reason) {
    Application application = application(true);
    assertThatThrownBy(() -> application.overridePayment(actor, reason))
        .isInstanceOf(IllegalArgumentException.class);
    assertThat(application.canEnterReview()).isFalse();
    assertThat(application.getPaymentOverrideByUserId()).isNull();
  }

  @ParameterizedTest
  @CsvSource({"true,true,ELIGIBLE", "false,true,NOT_ELIGIBLE", "false,false,UNDER_REVIEW"})
  void reevaluationCanCorrectEligibleAndIneligibleOutcomes(
      boolean eligible, boolean complete, ApplicationStatus expected) {
    Application application = application(false);
    application.submit("Submitted");
    application.moveToUnderReview(actor, "Verified");
    application.applyEvaluationOutcome(true, true, "Initial eligibility");
    application.applyEvaluationOutcome(false, true, "Evidence corrected");
    application.applyEvaluationOutcome(eligible, complete, "Latest evaluation");
    assertThat(application.getStatus()).isEqualTo(expected);
    assertThat(application.getStatusReason()).isEqualTo("Latest evaluation");
  }

  @ParameterizedTest
  @ValueSource(strings = {"UNDER_REVIEW", "NOT_ELIGIBLE", "UNDER_ACADEMIC_REVIEW"})
  void finalRejectionIsAvailableOnlyAtReviewStagesAfterChoicesAreExhausted(String stage) {
    Application application = application(false);
    application.submit("Submitted");
    application.moveToUnderReview(actor, "Verified");
    if (stage.equals("NOT_ELIGIBLE"))
      application.applyEvaluationOutcome(false, true, "No eligible choice");
    if (stage.equals("UNDER_ACADEMIC_REVIEW")) {
      application.applyEvaluationOutcome(true, true, "Eligible");
      application.enterAcademicReview("Review");
      application.continueAfterChoiceRejection("Next choice rejected");
    }
    application.rejectAfterAllChoices("All choices exhausted");
    assertThat(application.getStatus()).isEqualTo(ApplicationStatus.REJECTED);
    assertThat(application.getStatusReason()).isEqualTo("All choices exhausted");
  }

  @ParameterizedTest
  @ValueSource(strings = {"first", "blankFirst", "last", "blankLast"})
  void officialNameCorrectionsRequireBothLegalNames(String missing) {
    Application application = application(false);
    assertThatThrownBy(
            () ->
                application.synchronizeOfficialName(
                    missing.equals("first") ? null : missing.equals("blankFirst") ? " " : "Tariro",
                    null,
                    missing.equals("last") ? null : missing.equals("blankLast") ? " " : "Moyo"))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("required");
  }

  @ParameterizedTest
  @NullAndEmptySource
  @ValueSource(strings = {" ", " Nyasha "})
  void officialNameCorrectionNormalizesOptionalMiddleNames(String middle) {
    Application application = application(false);
    application.synchronizeOfficialName(" Tariro ", middle, " Moyo ");
    assertThat(application.getOfficialDisplayName())
        .isEqualTo(middle != null && !middle.isBlank() ? "Tariro Nyasha Moyo" : "Tariro Moyo");
    assertThat(application.getApplicant().getDisplayName()).isEqualTo("Tariro Moyo");
  }

  @Test
  void ageUsesTheDraftOrSubmissionDateInHarareAndNeverTheReportDate() {
    Application draft = application(false);
    assertThat(draft.ageAtApplication()).isNull();
    org.springframework.test.util.ReflectionTestUtils.setField(
        applicant, "dateOfBirth", LocalDate.of(2000, 8, 12));
    org.springframework.test.util.ReflectionTestUtils.setField(
        draft, "createdAt", Instant.parse("2026-08-11T19:00:00Z"));
    assertThat(draft.ageAtApplication()).isEqualTo(25);
    org.springframework.test.util.ReflectionTestUtils.setField(
        draft, "submittedAt", Instant.parse("2026-08-11T23:00:00Z"));
    assertThat(draft.applicationDate()).isEqualTo(LocalDate.of(2026, 8, 12));
    assertThat(draft.ageAtApplication()).isEqualTo(26);
    org.springframework.test.util.ReflectionTestUtils.setField(applicant, "dateOfBirth", null);
    assertThat(draft.ageAtApplication()).isNull();
  }

  @Test
  void applicantWithdrawalPreservesTheOwnerAndOriginalActorOnRetry() {
    var draft = application(false);
    var owner = applicant.getUserId();
    var reviewer = UUID.randomUUID();
    String reason = "Applicant requested withdrawal";
    assertThatThrownBy(() -> draft.requestWithdrawal(reviewer, reason, NOW))
        .isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
    for (String invalid : java.util.Arrays.asList(null, "short", "x".repeat(1001))) {
      assertThatThrownBy(() -> draft.requestWithdrawal(owner, invalid, NOW))
          .isInstanceOf(IllegalArgumentException.class);
    }
    assertThat(draft.requestWithdrawal(owner, reason, NOW)).isTrue();
    assertThat(draft.requestWithdrawal(owner, reason, NOW.plusSeconds(10))).isFalse();
    assertThatThrownBy(() -> draft.requestWithdrawal(owner, "A second explanation", NOW))
        .hasMessageContaining("already");
    assertThat(draft.recordWithdrawal(reviewer, reason, NOW)).isTrue();
    assertThat(draft.recordWithdrawal(reviewer, reason, NOW.plusSeconds(10))).isFalse();
    assertThatThrownBy(() -> draft.recordWithdrawal(reviewer, "A second explanation", NOW))
        .hasMessageContaining("original");
    assertThatThrownBy(() -> draft.recordWithdrawal(owner, reason, NOW))
        .hasMessageContaining("original");
    for (var state : java.util.List.of(ApplicationStatus.WITHDRAWN, ApplicationStatus.CONVERTED)) {
      var closed = application(false);
      org.springframework.test.util.ReflectionTestUtils.setField(closed, "status", state);
      assertThatThrownBy(() -> closed.requestWithdrawal(owner, reason, NOW))
          .hasMessageContaining("closed");
      if (state == ApplicationStatus.CONVERTED)
        assertThatThrownBy(() -> closed.recordWithdrawal(reviewer, reason, NOW))
            .hasMessageContaining("Registry");
    }
  }

  @ParameterizedTest
  @org.junit.jupiter.params.provider.EnumSource(ApplicationStatus.class)
  void amendmentsReturnOnlyUndecidedApplicationsToChecks(ApplicationStatus stage) {
    var candidate = application(false);
    org.springframework.test.util.ReflectionTestUtils.setField(candidate, "status", stage);
    var undecided =
        java.util.Set.of(
                ApplicationStatus.UNDER_REVIEW,
                ApplicationStatus.ELIGIBLE,
                ApplicationStatus.NOT_ELIGIBLE,
                ApplicationStatus.UNDER_ACADEMIC_REVIEW)
            .contains(stage);
    assertThat(candidate.permitsUndecidedChoiceChange()).isEqualTo(undecided);
    if (undecided) {
      candidate.returnForChoiceChecks("Revised first choice");
      assertThat(candidate.getStatus()).isEqualTo(ApplicationStatus.UNDER_REVIEW);
    } else
      assertThatThrownBy(() -> candidate.returnForChoiceChecks("Revised first choice"))
          .hasMessageContaining("undecided");
  }

  @Test
  void aCorrectionApprovalMustMatchThisStageAndVersionAndStayWithinAdmissions() {
    var candidate = application(false);
    var correction = org.mockito.Mockito.mock(AdmissionDecisionCorrection.class);
    org.springframework.test.util.ReflectionTestUtils.setField(
        candidate, "status", ApplicationStatus.OFFERED);
    assertThatThrownBy(() -> candidate.reopenForApprovedCorrection(correction))
        .hasMessageContaining("Refresh");
    org.mockito.Mockito.when(correction.state()).thenReturn("APPLIED");
    assertThatThrownBy(() -> candidate.reopenForApprovedCorrection(correction))
        .hasMessageContaining("Refresh");
    org.mockito.Mockito.when(correction.originalStatus()).thenReturn(ApplicationStatus.OFFERED);
    org.mockito.Mockito.when(correction.applicationVersion()).thenReturn(5L);
    assertThatThrownBy(() -> candidate.reopenForApprovedCorrection(correction))
        .hasMessageContaining("Refresh");
    org.mockito.Mockito.when(correction.applicationVersion()).thenReturn(candidate.getVersion());
    org.springframework.test.util.ReflectionTestUtils.setField(
        candidate, "status", ApplicationStatus.CONVERTED);
    org.mockito.Mockito.when(correction.originalStatus()).thenReturn(ApplicationStatus.CONVERTED);
    assertThatThrownBy(() -> candidate.reopenForApprovedCorrection(correction))
        .hasMessageContaining("Refresh");
  }

  private Application application(boolean paymentRequired) {
    return new Application(
        UUID.randomUUID(),
        "AUG26",
        "August intake",
        START,
        END,
        3,
        applicant,
        type,
        "APP-1",
        paymentRequired);
  }
}
