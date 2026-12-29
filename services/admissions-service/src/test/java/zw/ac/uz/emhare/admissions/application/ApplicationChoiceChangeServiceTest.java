package zw.ac.uz.emhare.admissions.application;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.time.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.*;
import org.springframework.security.access.AccessDeniedException;
import zw.ac.uz.emhare.admissions.domain.model.*;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.*;
import zw.ac.uz.emhare.admissions.integration.AcademicSetupCatalogueClient;
import zw.ac.uz.emhare.admissions.integration.CoreIdentityClient.*;

/** Choice-change rights, effective windows and repeat decisions. @author Tinashe K */
class ApplicationChoiceChangeServiceTest {
  private final UUID caseId = UUID.randomUUID(),
      owner = UUID.randomUUID(),
      intakeId = UUID.randomUUID(),
      requestId = UUID.randomUUID();
  private final Instant now = Instant.parse("2027-02-01T00:00:00Z");
  private final IntakeChoiceChangeWindowRepository windows = mock();
  private final ApplicationChoiceChangeRepository changes = mock();
  private final ApplicationRepository cases = mock();
  private final AcademicSetupCatalogueClient catalogue = mock();
  private final ApplicantApplicationWorkspaceService workspace = mock();
  private final ProgrammeChoiceDecisionRepository decisions = mock();
  private final AcademicReviewRepository reviews = mock();
  private final AdmissionsRollingWorkflowService workflow = mock();
  private final zw.ac.uz.emhare.common.persistence.RegisterReader reader = mock();
  private final ApplicationChoiceChangeService service =
      new ApplicationChoiceChangeService(
          windows,
          changes,
          cases,
          catalogue,
          workspace,
          decisions,
          reviews,
          mock(),
          workflow,
          Clock.fixed(now, ZoneOffset.UTC),
          reader);
  private final Application application = mock();
  private final List<ProgrammeChoiceSelection> original =
      List.of(new ProgrammeChoiceSelection(UUID.randomUUID(), List.of()));
  private final List<ProgrammeChoiceSelection> proposed =
      List.of(new ProgrammeChoiceSelection(UUID.randomUUID(), List.of()));
  private final String reason = "Revised academic preference";
  private final CoreCurrentUserProfile applicant = profile(owner);
  private final CoreCurrentUserProfile officer =
      profile(UUID.randomUUID(), "ADMISSIONS_CASE_READ", "ADMISSIONS_CHOICE_CHANGE_DECIDE");

  static CoreCurrentUserProfile profile(UUID id, String... duties) {
    return new CoreCurrentUserProfile(
        new CoreUserSummary(id, null, "operator", null, "Operator", "ACTIVE"),
        List.of(),
        List.of(),
        List.of(duties),
        true);
  }

  @BeforeEach
  void activeUndecidedCase() {
    history(List.of());
    when(cases.lockActiveApplication(caseId)).thenReturn(Optional.of(application));
    var identity = mock(Applicant.class);
    when(application.getApplicant()).thenReturn(identity);
    when(identity.getUserId()).thenReturn(owner);
    when(application.getId()).thenReturn(caseId);
    when(application.getIntakeId()).thenReturn(intakeId);
    when(application.permitsUndecidedChoiceChange()).thenReturn(true);
    when(workspace.savedPreferenceOrder(caseId)).thenReturn(original);
  }

  private void history(List<ApplicationChoiceChange> items) {
    when(reader.read(
            eq(ApplicationChoiceChange.class),
            anyString(),
            eq(Map.of("application", caseId)),
            anyMap(),
            anyString(),
            anyMap(),
            any()))
        .thenReturn(new org.springframework.data.domain.PageImpl<>(items));
    when(changes.existsByApplicationIdAndOutcome(caseId, "PENDING"))
        .thenReturn(items.stream().anyMatch(row -> "PENDING".equals(row.outcome())));
  }

  IntakeChoiceChangeWindow openWindow() {
    var window = new IntakeChoiceChangeWindow(intakeId);
    window.configure(now, now.plusSeconds(3600), "Approved change period");
    when(windows.findByIntakeId(intakeId)).thenReturn(Optional.of(window));
    return window;
  }

  ApplicationChoiceChange change() {
    return new ApplicationChoiceChange(caseId, requestId, original, proposed, reason, owner, now);
  }

  @Test
  void persistsAnOpenPeriodAndRejectsStaleOrArchivedEdits() {
    var intake = mock(AcademicSetupCatalogueClient.AcademicAdmissionsIntake.class);
    when(catalogue.getAdmissionsIntake(intakeId)).thenReturn(intake);
    assertThat(service.window(intakeId).opensAt()).isNull();
    when(windows.saveAndFlush(any())).thenAnswer(call -> call.getArgument(0));
    assertThat(service.configure(intakeId, now, now.plusSeconds(3600), null, null).opensAt())
        .isEqualTo(now);
    var saved = openWindow();
    assertThat(service.window(intakeId).closesAt()).isEqualTo(now.plusSeconds(3600));
    assertThatThrownBy(
            () -> service.configure(intakeId, null, null, saved.getVersion() + 1, reason))
        .hasMessageContaining("updated");
    assertThatThrownBy(() -> service.configure(intakeId, null, null, saved.getVersion(), null))
        .hasMessageContaining("Explain");
    assertThat(service.configure(intakeId, null, null, saved.getVersion(), reason).closesAt())
        .isNull();
    when(intake.status()).thenReturn("ARCHIVED");
    assertThatThrownBy(() -> service.configure(intakeId, null, null, saved.getVersion(), reason))
        .hasMessageContaining("Archived");
  }

  @Test
  void administratorCanReviewWithoutAssignmentsButOwnershipReasonsAndActorStillApply() {
    var administrator =
        new CoreCurrentUserProfile(
            officer.user(), List.of(), List.of("system-admin"), List.of(), true);
    var pending = change();
    history(List.of(pending));
    assertThat(service.inspect(caseId, administrator, true, Map.of()).history()).hasSize(1);
    assertThatThrownBy(() -> service.inspect(caseId, administrator, false, Map.of()))
        .isInstanceOf(AccessDeniedException.class);
    when(changes.findByApplicationIdAndId(caseId, requestId)).thenReturn(Optional.of(pending));
    assertThatThrownBy(() -> service.decide(caseId, requestId, administrator, false, ""))
        .isInstanceOf(IllegalArgumentException.class);
    assertThat(pending.outcome()).isEqualTo("PENDING");
    service.decide(caseId, requestId, administrator, false, reason);
    verify(changes).saveAndFlush(pending);
    assertThat(pending.outcome()).isEqualTo("REJECTED");
    assertThat(pending.decidedAt()).isEqualTo(now);
    assertThat(org.springframework.test.util.ReflectionTestUtils.getField(pending, "decidedBy"))
        .isEqualTo(administrator.user().id());
  }

  @Test
  void onlyAnActiveIdentifiedOperationalRealmAdministratorInheritsAdmissionsDuties() {
    var roles = List.of("system-admin");
    var disabled = new CoreUserSummary(owner, null, "admin", null, "Administrator", "DISABLED");
    var active = officer.user();
    for (var invalid :
        List.of(
            new CoreCurrentUserProfile(null, List.of(), roles, List.of(), true),
            new CoreCurrentUserProfile(profile(null).user(), List.of(), roles, List.of(), true),
            new CoreCurrentUserProfile(disabled, List.of(), roles, List.of(), true),
            new CoreCurrentUserProfile(active, List.of(), roles, List.of(), false),
            new CoreCurrentUserProfile(active, List.of(), null, List.of(), true),
            new CoreCurrentUserProfile(
                active, List.of(), List.of("System Administrator"), List.of(), true))) {
      assertThatThrownBy(() -> service.inspect(caseId, invalid, true, Map.of()))
          .isInstanceOf(AccessDeniedException.class);
    }
    var administrator = new CoreCurrentUserProfile(active, List.of(), roles, List.of(), true);
    assertThat(administrator.hasCapability("FINANCE_PAYMENT_CONFIRM")).isFalse();
  }

  @Test
  void ordinaryStaffCanStillCombineGovernedGrantsWithAnExplicitCasePermission() {
    var actor = officer.user();
    var grant =
        new AuthorizationGrantSummary(
            UUID.randomUUID(),
            "CHOICE_REVIEWER",
            "ADMISSIONS_CHOICE_CHANGE_DECIDE",
            "SYSTEM",
            null);
    var authorized =
        new CoreCurrentUserProfile(
            actor,
            List.of(),
            List.of(),
            List.of("ADMISSIONS_CASE_READ"),
            true,
            new AuthorizationAccessSummary(actor.id(), List.of(grant), List.of(), 1));
    assertThat(service.inspect(caseId, authorized, true, Map.of()).canRequest()).isFalse();
    assertThat(authorized.hasCapability("ADMISSIONS_APPLICATION_WITHDRAW")).isFalse();
  }

  @Test
  void ownerSeesChoiceRequestAvailabilityAndDecisionHistory() {
    assertThat(service.inspect(caseId, applicant, false, Map.of()).canRequest()).isFalse();
    openWindow();
    assertThat(service.inspect(caseId, applicant, false, Map.of()).canRequest()).isTrue();
    history(List.of(change()));
    var pending = service.inspect(caseId, applicant, false, Map.of());
    assertThat(pending.canRequest()).isFalse();
    assertThat(pending.totalElements()).isEqualTo(1);
    verify(workspace)
        .programmeOptionsForCase(
            caseId, List.of(original.getFirst().programmeId(), proposed.getFirst().programmeId()));
    assertThat(pending.history().getFirst().requested()).isEqualTo(proposed);
    var decided = change();
    decided.decide(false, "Applicant retained original choice", officer.user().id(), now);
    history(List.of(decided));
    assertThat(service.inspect(caseId, applicant, false, Map.of()).canRequest()).isTrue();
    when(application.permitsUndecidedChoiceChange()).thenReturn(false);
    assertThat(service.inspect(caseId, applicant, false, Map.of()).canRequest()).isFalse();
  }

  @ParameterizedTest
  @CsvSource({
    "ADMISSIONS_CASE_READ,false,true", "ADMISSIONS_APPLICATION_REVIEW,false,true",
    "ADMISSIONS_RESEARCH_CASE_READ,true,true", "ADMISSIONS_RESEARCH_CASE_READ,false,false",
    "UNRELATED,true,false"
  })
  void onlyAssignedCaseworkersCanInspectAmendments(
      String scope, boolean research, boolean allowed) {
    when(application.isResearchCase()).thenReturn(research);
    var checker = profile(UUID.randomUUID(), "ADMISSIONS_CHOICE_CHANGE_DECIDE", scope);
    if (allowed)
      assertThat(service.inspect(caseId, checker, true, Map.of()).canRequest()).isFalse();
    else
      assertThatThrownBy(() -> service.inspect(caseId, checker, true, Map.of()))
          .isInstanceOf(AccessDeniedException.class);
    assertThatThrownBy(() -> service.inspect(caseId, checker, false, Map.of()))
        .isInstanceOf(AccessDeniedException.class);
    assertThatThrownBy(() -> service.inspect(caseId, applicant, true, Map.of()))
        .isInstanceOf(AccessDeniedException.class);
  }

  @Test
  void pendingRequestsFinalDecisionsAndMissingCasesPreventNewAmendments() {
    assertThatThrownBy(() -> service.request(caseId, applicant, requestId, proposed, reason))
        .hasMessageContaining("open period");
    openWindow();
    var recordedDecision = mock(ProgrammeChoiceDecision.class);
    when(decisions.findAllByApplicationIdAndDeletedAtIsNullOrderByDecidedAtDesc(caseId))
        .thenReturn(List.of(recordedDecision));
    assertThatThrownBy(() -> service.request(caseId, applicant, requestId, proposed, reason))
        .hasMessageContaining("undecided");
    when(decisions.findAllByApplicationIdAndDeletedAtIsNullOrderByDecidedAtDesc(caseId))
        .thenReturn(List.of());
    when(changes.existsByApplicationIdAndOutcome(caseId, "PENDING")).thenReturn(true);
    assertThatThrownBy(() -> service.request(caseId, applicant, requestId, proposed, reason))
        .hasMessageContaining("awaiting");
    when(changes.existsByApplicationIdAndOutcome(caseId, "PENDING")).thenReturn(false);
    service.request(caseId, applicant, requestId, proposed, reason);
    verify(workspace).checkProgrammeSelections(application, proposed);
    verify(changes).save(any(ApplicationChoiceChange.class));
    history(List.of());
    when(cases.lockActiveApplication(caseId)).thenReturn(Optional.empty());
    assertThatThrownBy(() -> service.inspect(caseId, applicant, false, Map.of()))
        .hasMessageContaining("not found");
  }

  @Test
  void sameRequestIdCannotReplaceTheRequestedRankingOrReason() {
    when(changes.findByApplicationIdAndRequestId(caseId, requestId))
        .thenReturn(Optional.of(change()));
    service.request(caseId, applicant, requestId, proposed, "  " + reason + "  ");
    assertThatThrownBy(() -> service.request(caseId, applicant, requestId, original, reason))
        .hasMessageContaining("identifier");
    assertThatThrownBy(
            () ->
                service.request(caseId, applicant, requestId, proposed, "New reason for amendment"))
        .hasMessageContaining("identifier");
    verify(changes, never()).save(any());
  }

  @Test
  void aStaleOrMissingRequestCannotBeApprovedButAStalePendingRequestCanBeRejected() {
    assertThatThrownBy(() -> service.decide(caseId, requestId, officer, true, reason))
        .hasMessageContaining("not found");
    var pending = change();
    when(changes.findByApplicationIdAndId(caseId, requestId)).thenReturn(Optional.of(pending));
    when(application.permitsUndecidedChoiceChange()).thenReturn(false);
    assertThatThrownBy(() -> service.decide(caseId, requestId, officer, true, reason))
        .hasMessageContaining("decision");
    when(application.permitsUndecidedChoiceChange()).thenReturn(true);
    when(workspace.savedPreferenceOrder(caseId)).thenReturn(proposed);
    assertThatThrownBy(() -> service.decide(caseId, requestId, officer, true, reason))
        .hasMessageContaining("preferences");
    service.decide(caseId, requestId, officer, false, reason);
    service.decide(caseId, requestId, officer, false, reason);
    verify(changes, times(1)).saveAndFlush(pending);
    verifyNoInteractions(workflow);
  }

  @Test
  void approvalCancelsOnlyUnfinishedReviewsAndRerunsEligibilityOnce() {
    var pending = change();
    when(changes.findByApplicationIdAndId(caseId, requestId)).thenReturn(Optional.of(pending));
    var prior = new ArrayList<AcademicReview>();
    for (var state : AcademicReviewStatus.values()) {
      var review = mock(AcademicReview.class);
      when(review.getStatus()).thenReturn(state);
      prior.add(review);
    }
    when(reviews.findAllByApplicationIdAndDeletedAtIsNullOrderByCreatedAtDesc(caseId))
        .thenReturn(prior);
    service.decide(caseId, requestId, officer, true, reason);
    service.decide(caseId, requestId, officer, true, reason);
    verify(workflow).recalculateEligibility(caseId, officer.user().id());
    for (var review : prior) {
      boolean closed =
          Set.of(AcademicReviewStatus.CANCELLED, AcademicReviewStatus.COMPLETED)
              .contains(review.getStatus());
      verify(review, times(closed ? 0 : 1)).cancel(now);
    }
  }
}
