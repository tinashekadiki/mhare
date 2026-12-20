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
import zw.ac.uz.emhare.admissions.integration.AdmissionsIntegrationOutboxService;
import zw.ac.uz.emhare.admissions.integration.CoreIdentityClient.*;

/** Exercises independent duties and stale correction boundaries. @author Tinashe K */
class DecisionCorrectionAccessTest {
  private final UUID caseId = UUID.randomUUID(),
      requestId = UUID.randomUUID(),
      maker = UUID.randomUUID(),
      checker = UUID.randomUUID();
  private final Instant now = Instant.parse("2027-04-01T00:00:00Z");
  private final String evidence = "The wrong recommendation was recorded.";
  private static final String REQUEST = "ADMISSIONS_DECISION_CORRECTION_REQUEST",
      APPROVE = "ADMISSIONS_DECISION_CORRECTION_APPROVE",
      CASE = "ADMISSIONS_CASE_READ";
  private final ApplicationRepository applications = mock();
  private final AdmissionDecisionCorrectionRepository corrections = mock();
  private final AdmissionOfferRepository offers = mock();
  private final AdmissionsIntegrationOutboxService events = mock();
  private final ApplicantApplicationWorkspaceService workspace = mock();
  private final AdmissionCorrectionRegister register = mock();
  private final AdmissionDecisionCorrectionService service =
      new AdmissionDecisionCorrectionService(
          applications,
          corrections,
          offers,
          mock(),
          mock(),
          mock(),
          mock(),
          mock(),
          mock(),
          workspace,
          events,
          Clock.fixed(now, ZoneOffset.UTC),
          register);
  private final Application application = mock();
  private final CoreCurrentUserProfile requester = profile(maker, CASE, REQUEST),
      approver = profile(checker, CASE, APPROVE);

  private CoreCurrentUserProfile profile(UUID id, String... duties) {
    return new CoreCurrentUserProfile(
        new CoreUserSummary(id, null, "operator", null, "Operator", "ACTIVE"),
        List.of(),
        List.of(),
        List.of(duties),
        true);
  }

  private AdmissionDecisionCorrection newCorrection(ApplicationStatus stage) {
    return new AdmissionDecisionCorrection(caseId, requestId, stage, 3, evidence, maker, now);
  }

  @BeforeEach
  void currentCase() {
    when(applications.lockActiveApplication(caseId)).thenReturn(Optional.of(application));
    when(application.getStatus()).thenReturn(ApplicationStatus.ACCEPTED);
    when(application.getVersion()).thenReturn(3L);
    when(corrections.saveAndFlush(any())).thenAnswer(call -> call.getArgument(0));
  }

  @ParameterizedTest
  @CsvSource({
    "ADMISSIONS_CASE_READ,false,true",
    "ADMISSIONS_APPLICATION_REVIEW,false,true",
    "ADMISSIONS_RESEARCH_CASE_READ,true,true",
    "ADMISSIONS_RESEARCH_CASE_READ,false,false",
    "NO_CASE_GRANT,true,false"
  })
  void caseAndCorrectionDutiesAreBothRequired(String grant, boolean research, boolean permitted) {
    when(application.isResearchCase()).thenReturn(research);
    for (String duty : List.of(REQUEST, APPROVE)) {
      var staff = profile(maker, grant, duty);
      if (permitted) {
        var row = newCorrection(ApplicationStatus.ACCEPTED);
        when(register.history(caseId, 1, 25, Map.of("search", "evidence")))
            .thenReturn(new org.springframework.data.domain.PageImpl<>(List.of(row)));
        when(corrections.findFirstByApplicationIdAndStateInOrderByRequestedAtDesc(
                eq(caseId), anyList()))
            .thenReturn(Optional.of(row));
        var result = service.list(caseId, staff, 1, 25, Map.of("search", "evidence"));
        assertThat(result.pending().evidence()).isEqualTo(evidence);
        assertThat(result.items())
            .extracting(AdmissionDecisionCorrectionService.View::evidence)
            .containsExactly(evidence);
      } else
        assertThatThrownBy(() -> service.list(caseId, staff, 0, 25, Map.of()))
            .isInstanceOf(AccessDeniedException.class);
    }
    assertThatThrownBy(() -> service.list(caseId, profile(maker, grant), 0, 25, Map.of()))
        .isInstanceOf(AccessDeniedException.class);
    assertThatThrownBy(() -> service.request(caseId, requestId, evidence, approver))
        .isInstanceOf(AccessDeniedException.class);
    assertThatThrownBy(() -> service.decide(caseId, requestId, true, evidence, requester))
        .isInstanceOf(AccessDeniedException.class);
  }

  @Test
  void correctionsHaveOneActiveRequestAndRetriesMustMatchTheOriginalMakerAndEvidence() {
    var created = service.request(caseId, requestId, evidence, requester);
    assertThat(created.originalStatus()).isEqualTo("ACCEPTED");
    var prior = newCorrection(ApplicationStatus.ACCEPTED);
    when(corrections.findByApplicationIdAndRequestId(caseId, requestId))
        .thenReturn(Optional.of(prior));
    assertThat(service.request(caseId, requestId, "  " + evidence, requester).requestedBy())
        .isEqualTo(maker);
    assertThatThrownBy(
            () ->
                service.request(
                    caseId, requestId, "An unrelated outcome needs correction.", requester))
        .hasMessageContaining("identifier");
    assertThatThrownBy(
            () -> service.request(caseId, requestId, evidence, profile(checker, CASE, REQUEST)))
        .hasMessageContaining("identifier");
    when(corrections.existsByApplicationIdAndStateIn(eq(caseId), any())).thenReturn(true);
    assertThatThrownBy(() -> service.request(caseId, UUID.randomUUID(), evidence, requester))
        .hasMessageContaining("still open");
    verify(corrections).saveAndFlush(any());
  }

  @Test
  void missingCaseOrCorrectionDoesNotCreateAReplacement() {
    assertThatThrownBy(() -> service.decide(caseId, requestId, true, evidence, approver))
        .hasMessageContaining("Correction not found");
    when(applications.lockActiveApplication(caseId)).thenReturn(Optional.empty());
    assertThatThrownBy(() -> service.list(caseId, requester, 0, 25, Map.of()))
        .hasMessageContaining("Application not found");
    verify(corrections, never()).saveAndFlush(any());
  }

  @Test
  void staleVersionOrPriorStageCanOnlyBeRejected() {
    var pending = newCorrection(ApplicationStatus.ACCEPTED);
    when(corrections.findByApplicationIdAndId(caseId, requestId)).thenReturn(Optional.of(pending));
    when(application.getVersion()).thenReturn(4L);
    assertThatThrownBy(() -> service.decide(caseId, requestId, true, evidence, approver))
        .hasMessageContaining("changed");
    when(application.getVersion()).thenReturn(3L);
    when(application.getStatus()).thenReturn(ApplicationStatus.OFFERED);
    assertThatThrownBy(() -> service.decide(caseId, requestId, true, evidence, approver))
        .hasMessageContaining("changed");
    assertThat(service.decide(caseId, requestId, false, evidence, approver).state())
        .isEqualTo("REJECTED");
    assertThat(service.decide(caseId, requestId, false, evidence, approver).decidedBy())
        .isEqualTo(checker);
    assertThatThrownBy(() -> service.decide(caseId, requestId, true, evidence, approver))
        .hasMessageContaining("different decision");
    verifyNoInteractions(workspace, events);
  }

  @ParameterizedTest
  @CsvSource({"ACCEPTED,true", "CONVERTED,false"})
  void registryHandoffRemainsOwnedByRegistryAndApprovalsAreIdempotent(
      ApplicationStatus stage, boolean inFlight) {
    var pending = newCorrection(stage);
    when(application.getStatus()).thenReturn(stage);
    when(corrections.findByApplicationIdAndId(caseId, requestId)).thenReturn(Optional.of(pending));
    var existing = mock(AdmissionOffer.class);
    when(existing.getConversionRequestedAt()).thenReturn(inFlight ? now : null);
    when(offers.lockForApplicationWithdrawal(caseId)).thenReturn(List.of(existing));
    assertThat(service.decide(caseId, requestId, true, evidence, approver).state())
        .isEqualTo("AWAITING_REGISTRY");
    assertThat(service.decide(caseId, requestId, true, evidence, approver).state())
        .isEqualTo("AWAITING_REGISTRY");
    assertThatThrownBy(() -> service.decide(caseId, requestId, false, evidence, approver))
        .hasMessageContaining("different decision");
    verify(corrections).saveAndFlush(pending);
    verifyNoInteractions(workspace, events);
  }
}
