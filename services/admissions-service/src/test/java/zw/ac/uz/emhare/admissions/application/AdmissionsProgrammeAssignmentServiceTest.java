package zw.ac.uz.emhare.admissions.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.ObjectMapper;
import zw.ac.uz.emhare.admissions.domain.model.*;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.*;

/** Admissions programme assignment required by ADR-0034. @author Tinashe K */
@ExtendWith(MockitoExtension.class)
class AdmissionsProgrammeAssignmentServiceTest {
  private static final Instant NOW = Instant.parse("2027-01-01T08:00:00Z");
  private static final String REASON = "Applicant counselled towards Computer Science.";

  @Mock private ApplicationRepository applications;
  @Mock private ApplicationProgrammeChoiceRepository choices;
  @Mock private AdmissionOfferRepository offers;
  @Mock private ProgrammeReassignmentEventRepository events;
  @Mock private ApplicantApplicationWorkspaceService workspace;
  @Mock private AdmissionsRollingWorkflowService workflow;

  private AdmissionsProgrammeAssignmentService service;
  private Application application;
  private final UUID applicationId = UUID.randomUUID();
  private final UUID actor = UUID.randomUUID();
  private final UUID newProgramme = UUID.randomUUID();

  @BeforeEach
  void setUp() {
    service =
        new AdmissionsProgrammeAssignmentService(
            applications,
            choices,
            offers,
            events,
            workspace,
            workflow,
            new ObjectMapper(),
            Clock.fixed(NOW, ZoneOffset.UTC));
    application = mock(Application.class);
    lenient().when(application.getId()).thenReturn(applicationId);
    lenient().when(application.getStatus()).thenReturn(ApplicationStatus.UNDER_ACADEMIC_REVIEW);
    lenient().when(application.permitsProgrammeAssignment()).thenReturn(true);
    lenient()
        .when(applications.lockActiveApplication(applicationId))
        .thenReturn(Optional.of(application));
    lenient()
        .when(offers.findAllByApplicationIdAndDeletedAtIsNullOrderByCreatedAtDesc(applicationId))
        .thenReturn(List.of());
  }

  @Test
  void assignmentLeavesOtherProgrammesOpenAndOpensFacultySelectionForTheNewOne() {
    ApplicationProgrammeChoice first = choice(1, ProgrammeChoiceStatus.UNDER_ACADEMIC_REVIEW);
    ApplicationProgrammeChoice second = choice(2, ProgrammeChoiceStatus.PENDING);
    ApplicationProgrammeChoice rejected = choice(3, ProgrammeChoiceStatus.REJECTED);
    when(choices.findAllByApplicationIdOrderByChoiceRankAsc(applicationId))
        .thenReturn(List.of(first, second, rejected));
    ApplicationProgrammeChoice assigned = assignedChoice(4);
    UUID entryOption = UUID.randomUUID();
    when(workspace.appendAssignedProgramme(
            eq(application),
            eq(new ProgrammeChoiceSelection(newProgramme, List.of(entryOption))),
            eq(4)))
        .thenReturn(assigned);
    when(workflow.openAssignedProgramme(application, assigned, actor)).thenReturn(true);

    var result =
        service.assign(applicationId, newProgramme, List.of(entryOption), "  " + REASON, actor);

    assertThat(result.programmeChoiceId()).isEqualTo(assigned.getId());
    assertThat(result.choiceRank()).isEqualTo(4);
    assertThat(result.facultySelectionOpened()).isTrue();
    assertThat(first.getChoiceStatus()).isEqualTo(ProgrammeChoiceStatus.UNDER_ACADEMIC_REVIEW);
    assertThat(second.getChoiceStatus()).isEqualTo(ProgrammeChoiceStatus.PENDING);
    verify(choices, never()).saveAllAndFlush(any());

    ArgumentCaptor<ProgrammeReassignmentEvent> event =
        ArgumentCaptor.forClass(ProgrammeReassignmentEvent.class);
    verify(events).save(event.capture());
    assertThat(event.getValue().getOutcome())
        .isEqualTo(ProgrammeReassignmentOutcome.ADMISSIONS_ASSIGNMENT);
    assertThat(event.getValue().getRejectedProgrammeChoice()).isSameAs(first);
    assertThat(event.getValue().getSelectedProgrammeChoice()).isSameAs(assigned);
    assertThat(event.getValue().getRoutedByUserId()).isEqualTo(actor);
    assertThat(event.getValue().getEvidenceJson())
        .contains("\"policy\":\"ADR-0034\"")
        .contains("\"reason\":\"" + REASON + "\"")
        .contains("\"facultySelectionOpened\":true")
        .contains(second.getProgrammeId().toString())
        .doesNotContain(rejected.getProgrammeId().toString());
  }

  @Test
  void rejectedApplicationReferencesTheLastChoiceAndWaitsWhenReviewCannotOpen() {
    ApplicationProgrammeChoice first = choice(1, ProgrammeChoiceStatus.REJECTED);
    ApplicationProgrammeChoice second = choice(2, ProgrammeChoiceStatus.REJECTED);
    when(application.getStatus()).thenReturn(ApplicationStatus.REJECTED);
    when(choices.findAllByApplicationIdOrderByChoiceRankAsc(applicationId))
        .thenReturn(List.of(first, second));
    ApplicationProgrammeChoice assigned = assignedChoice(3);
    when(workspace.appendAssignedProgramme(
            eq(application), eq(new ProgrammeChoiceSelection(newProgramme, List.of())), eq(3)))
        .thenReturn(assigned);

    var result = service.assign(applicationId, newProgramme, null, REASON, actor);

    assertThat(result.facultySelectionOpened()).isFalse();
    ArgumentCaptor<ProgrammeReassignmentEvent> event =
        ArgumentCaptor.forClass(ProgrammeReassignmentEvent.class);
    verify(events).save(event.capture());
    assertThat(event.getValue().getRejectedProgrammeChoice()).isSameAs(second);
    assertThat(event.getValue().getEvidenceJson()).contains("\"openProgrammeIds\":[]");
  }

  @Test
  void theHighestRankedOpenProgrammeIsTheReference() {
    ApplicationProgrammeChoice first = choice(1, ProgrammeChoiceStatus.PENDING);
    ApplicationProgrammeChoice second = choice(2, ProgrammeChoiceStatus.INELIGIBLE);
    when(choices.findAllByApplicationIdOrderByChoiceRankAsc(applicationId))
        .thenReturn(List.of(second, first));
    ApplicationProgrammeChoice assigned = assignedChoice(3);
    when(workspace.appendAssignedProgramme(any(), any(), eq(3))).thenReturn(assigned);

    service.assign(applicationId, newProgramme, List.of(), REASON, actor);

    ArgumentCaptor<ProgrammeReassignmentEvent> event =
        ArgumentCaptor.forClass(ProgrammeReassignmentEvent.class);
    verify(events).save(event.capture());
    assertThat(event.getValue().getRejectedProgrammeChoice()).isSameAs(first);
    assertThat(second.getChoiceStatus()).isEqualTo(ProgrammeChoiceStatus.INELIGIBLE);
  }

  @Test
  void assignmentIsRefusedAfterAnAdmissionDecisionOrOffer() {
    when(application.permitsProgrammeAssignment()).thenReturn(false);
    assertThatThrownBy(() -> service.assign(applicationId, newProgramme, List.of(), REASON, actor))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("before an admission decision");

    when(application.permitsProgrammeAssignment()).thenReturn(true);
    when(offers.findAllByApplicationIdAndDeletedAtIsNullOrderByCreatedAtDesc(applicationId))
        .thenReturn(List.of(mock(AdmissionOffer.class)));
    assertThatThrownBy(() -> service.assign(applicationId, newProgramme, List.of(), REASON, actor))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("offer exists");
    verifyNothingWritten();
  }

  @Test
  void assignmentRequiresAReasonAProgrammeAndAKnownApplication() {
    assertThatThrownBy(() -> service.assign(applicationId, newProgramme, List.of(), " ", actor))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("reason");
    assertThatThrownBy(() -> service.assign(applicationId, newProgramme, List.of(), null, actor))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(
            () -> service.assign(applicationId, newProgramme, List.of(), "x".repeat(1001), actor))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("1000");
    assertThatThrownBy(() -> service.assign(applicationId, null, List.of(), REASON, actor))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("Select a programme");
    UUID unknown = UUID.randomUUID();
    when(applications.lockActiveApplication(unknown)).thenReturn(Optional.empty());
    assertThatThrownBy(() -> service.assign(unknown, newProgramme, List.of(), REASON, actor))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("not found");
    verifyNothingWritten();
  }

  @Test
  void aProgrammeAlreadyOnTheApplicationOrAnEmptyApplicationIsRefused() {
    ApplicationProgrammeChoice existing = choice(1, ProgrammeChoiceStatus.REJECTED);
    when(choices.findAllByApplicationIdOrderByChoiceRankAsc(applicationId))
        .thenReturn(List.of(existing));
    assertThatThrownBy(
            () ->
                service.assign(applicationId, existing.getProgrammeId(), List.of(), REASON, actor))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("already on the application");

    ApplicationProgrammeChoice deleted = choice(1, ProgrammeChoiceStatus.PENDING);
    deleted.markDeleted(actor);
    when(choices.findAllByApplicationIdOrderByChoiceRankAsc(applicationId))
        .thenReturn(List.of(deleted));
    assertThatThrownBy(() -> service.assign(applicationId, newProgramme, List.of(), REASON, actor))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("no programme choice");
    verifyNothingWritten();
  }

  private void verifyNothingWritten() {
    verify(workspace, never()).appendAssignedProgramme(any(), any(), anyInt());
    verify(events, never()).save(any());
  }

  private ApplicationProgrammeChoice choice(int rank, ProgrammeChoiceStatus status) {
    ApplicationProgrammeChoice choice =
        new ApplicationProgrammeChoice(application, snapshot(), rank);
    ReflectionTestUtils.setField(choice, "id", UUID.randomUUID());
    ReflectionTestUtils.setField(choice, "choiceStatus", status);
    return choice;
  }

  private ApplicationProgrammeChoice assignedChoice(int rank) {
    ApplicationProgrammeChoice choice =
        ApplicationProgrammeChoice.admissionsReassignment(application, snapshot(), rank);
    ReflectionTestUtils.setField(choice, "id", UUID.randomUUID());
    return choice;
  }

  private static ProgrammeSelectionSnapshot snapshot() {
    return new ProgrammeSelectionSnapshot(
        UUID.randomUUID(),
        UUID.randomUUID(),
        "P" + UUID.randomUUID().toString().substring(0, 6),
        "Programme",
        "Award",
        UUID.randomUUID(),
        "Department",
        "2027.1");
  }
}
