package zw.ac.uz.emhare.studentrecords.transfer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.ObjectMapper;
import zw.ac.uz.emhare.common.messaging.AcceptedOfferReadyForConversionEvent;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.ProgrammeEnrolmentStatus;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentProfile;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentProgrammeEnrolment;
import zw.ac.uz.emhare.studentrecords.conversion.infrastructure.persistence.StudentProfileRepository;
import zw.ac.uz.emhare.studentrecords.conversion.infrastructure.persistence.StudentProgrammeEnrolmentRepository;
import zw.ac.uz.emhare.studentrecords.integration.StudentRecordsIntegrationOutboxService;
import zw.ac.uz.emhare.studentrecords.registration.AcademicRegistrationCatalogueClient;
import zw.ac.uz.emhare.studentrecords.registration.AcademicRegistrationCatalogueClient.AcademicUnit;
import zw.ac.uz.emhare.studentrecords.registration.AcademicRegistrationCatalogueClient.ProgrammeTransferRoute;
import zw.ac.uz.emhare.studentrecords.transfer.domain.model.ProgrammeTransferDecision;
import zw.ac.uz.emhare.studentrecords.transfer.domain.model.ProgrammeTransferDecision.Stage;
import zw.ac.uz.emhare.studentrecords.transfer.domain.model.ProgrammeTransferDecision.Status;
import zw.ac.uz.emhare.studentrecords.transfer.domain.model.ProgrammeTransferRequest;
import zw.ac.uz.emhare.studentrecords.transfer.infrastructure.persistence.ProgrammeTransferDecisionRepository;
import zw.ac.uz.emhare.studentrecords.transfer.infrastructure.persistence.ProgrammeTransferRequestRepository;

/** Ordered programme-transfer route orchestration and atomic application. @author Tinashe K */
class ProgrammeTransferServiceTest {
  private static final Instant NOW = Instant.parse("2026-09-02T08:00:00Z");

  @Test
  void sameUnitAndFacultyCreateVisibleSkippedTargetStages() {
    Fixture fixture = fixture(true, true);

    fixture.submit();

    assertThat(fixture.capturedDecisions().get())
        .extracting(ProgrammeTransferDecision::getStatus)
        .containsExactly(
            Status.PENDING,
            Status.SKIPPED,
            Status.PENDING,
            Status.SKIPPED,
            Status.PENDING,
            Status.PENDING);
    assertThat(fixture.capturedDecisions().get())
        .extracting(ProgrammeTransferDecision::getDecisionStage)
        .containsExactly(Stage.values());
  }

  @Test
  void enforcesStageOrderThenClosesSourceAndCreatesSuccessorAtRegistryFinalApproval() {
    Fixture fixture = fixture(false, false);
    ProgrammeTransferSummary requested = fixture.submit();

    assertThatThrownBy(
            () ->
                fixture.service.decide(
                    requested.id(), Stage.CURRENT_FACULTY_APPROVAL, decision(), UUID.randomUUID()))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("CURRENT_DEPARTMENT_REVIEW");

    for (Stage stage : Stage.values()) {
      fixture.service.decide(requested.id(), stage, decision(), UUID.randomUUID());
    }

    assertThat(fixture.capturedRequest.get().getStatus())
        .isEqualTo(ProgrammeTransferRequest.Status.APPLIED);
    assertThat(fixture.source.getStatus()).isEqualTo(ProgrammeEnrolmentStatus.TRANSFERRED);
    assertThat(fixture.capturedRequest.get().getCreatedEnrolment())
        .satisfies(
            successor -> {
              assertThat(successor.getStatus()).isEqualTo(ProgrammeEnrolmentStatus.ACTIVE);
              assertThat(successor.getProgrammeCode()).isEqualTo("BCE");
              assertThat(successor.getPredecessorEnrolment()).isSameAs(fixture.source);
            });
    verify(fixture.outbox)
        .enqueueProgrammeTransferApplied(
            fixture.capturedRequest.get(), fixture.capturedRequest.get().getCreatedEnrolment());
  }

  private ProgrammeTransferService.Decision decision() {
    return new ProgrammeTransferService.Decision(
        true, "The stage evidence has been independently verified.", Map.of("verified", true));
  }

  private Fixture fixture(boolean sameUnit, boolean sameFaculty) {
    ProgrammeTransferRequestRepository requests = mock(ProgrammeTransferRequestRepository.class);
    ProgrammeTransferDecisionRepository decisions = mock(ProgrammeTransferDecisionRepository.class);
    StudentProfileRepository students = mock(StudentProfileRepository.class);
    StudentProgrammeEnrolmentRepository enrolments =
        mock(StudentProgrammeEnrolmentRepository.class);
    AcademicRegistrationCatalogueClient academic = mock(AcademicRegistrationCatalogueClient.class);
    StudentRecordsIntegrationOutboxService outbox =
        mock(StudentRecordsIntegrationOutboxService.class);
    AcceptedOfferReadyForConversionEvent conversion = conversion();
    StudentProfile student = new StudentProfile("R260001A", conversion);
    ReflectionTestUtils.setField(student, "id", UUID.randomUUID());
    student.activate(NOW.minusSeconds(3600));
    StudentProgrammeEnrolment source = new StudentProgrammeEnrolment(student, conversion);
    ReflectionTestUtils.setField(source, "id", UUID.randomUUID());
    source.activate(NOW.minusSeconds(3600));
    AcademicUnit sourceUnit = unit("CSE", "Department of Computer Science");
    AcademicUnit targetUnit = sameUnit ? sourceUnit : unit("ECE", "Department of Engineering");
    AcademicUnit sourceFaculty = unit("SCI", "Faculty of Science");
    AcademicUnit targetFaculty =
        sameFaculty ? sourceFaculty : unit("ENG", "Faculty of Engineering");
    UUID targetProgrammeId = UUID.randomUUID();
    UUID targetVersionId = UUID.randomUUID();
    when(students.findByIdAndDeletedAtIsNull(student.getId())).thenReturn(Optional.of(student));
    when(enrolments.findByIdAndDeletedAtIsNull(source.getId())).thenReturn(Optional.of(source));
    when(requests.existsBySourceEnrolmentIdAndStatusInAndDeletedAtIsNull(any(), any()))
        .thenReturn(false);
    when(academic.getProgrammeTransferRoute(
            source.getProgrammeId(), targetProgrammeId, targetVersionId))
        .thenReturn(
            new ProgrammeTransferRoute(
                source.getProgrammeId(),
                sourceUnit,
                sourceFaculty,
                targetProgrammeId,
                "BCE",
                "Computer Engineering",
                targetVersionId,
                "2026",
                targetUnit,
                targetFaculty,
                sameFaculty));
    AtomicReference<ProgrammeTransferRequest> capturedRequest = new AtomicReference<>();
    when(requests.saveAndFlush(any(ProgrammeTransferRequest.class)))
        .thenAnswer(
            invocation -> {
              ProgrammeTransferRequest request = invocation.getArgument(0);
              ReflectionTestUtils.setField(request, "id", UUID.randomUUID());
              capturedRequest.set(request);
              return request;
            });
    AtomicReference<List<ProgrammeTransferDecision>> capturedDecisions = new AtomicReference<>();
    when(decisions.saveAllAndFlush(any()))
        .thenAnswer(
            invocation -> {
              List<ProgrammeTransferDecision> route = invocation.getArgument(0);
              capturedDecisions.set(route);
              return route;
            });
    when(requests.findById(any()))
        .thenAnswer(invocation -> Optional.ofNullable(capturedRequest.get()));
    when(decisions.findAllByTransferRequestIdAndDeletedAtIsNullOrderByStageOrderAsc(any()))
        .thenAnswer(invocation -> capturedDecisions.get());
    when(decisions.findByTransferRequestIdAndDecisionStageAndDeletedAtIsNull(any(), any()))
        .thenAnswer(
            invocation ->
                capturedDecisions.get().stream()
                    .filter(item -> item.getDecisionStage() == invocation.getArgument(1))
                    .findFirst());
    when(decisions.findFirstByTransferRequestIdAndStatusAndDeletedAtIsNullOrderByStageOrderAsc(
            any(), any()))
        .thenAnswer(
            invocation ->
                capturedDecisions.get().stream()
                    .filter(item -> item.getStatus() == Status.PENDING)
                    .findFirst());
    when(enrolments.saveAndFlush(any(StudentProgrammeEnrolment.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));
    ProgrammeTransferService service =
        new ProgrammeTransferService(
            requests,
            decisions,
            students,
            enrolments,
            academic,
            outbox,
            new ObjectMapper(),
            Clock.fixed(NOW, ZoneOffset.UTC));
    return new Fixture(
        service,
        student,
        source,
        targetProgrammeId,
        targetVersionId,
        capturedRequest,
        capturedDecisions,
        outbox);
  }

  private AcademicUnit unit(String code, String name) {
    return new AcademicUnit(
        UUID.randomUUID(),
        UUID.randomUUID(),
        "DEPARTMENT",
        null,
        code,
        name,
        "ACTIVE",
        null,
        null,
        0);
  }

  private AcceptedOfferReadyForConversionEvent conversion() {
    return new AcceptedOfferReadyForConversionEvent(
        UUID.randomUUID(),
        2,
        NOW,
        UUID.randomUUID(),
        "APP-2026-0001",
        UUID.randomUUID(),
        "OFR-2026-0001",
        UUID.randomUUID(),
        UUID.randomUUID(),
        "APL-2026-0001",
        "LOCAL",
        "Tinashe",
        "Kadiki",
        "prof.kadiki@gmail.com",
        UUID.randomUUID(),
        UUID.randomUUID(),
        UUID.randomUUID(),
        "BCS",
        "Computer Science",
        UUID.randomUUID(),
        LocalDate.of(2026, 8, 1));
  }

  private record Fixture(
      ProgrammeTransferService service,
      StudentProfile student,
      StudentProgrammeEnrolment source,
      UUID targetProgrammeId,
      UUID targetVersionId,
      AtomicReference<ProgrammeTransferRequest> capturedRequest,
      AtomicReference<List<ProgrammeTransferDecision>> capturedDecisions,
      StudentRecordsIntegrationOutboxService outbox) {
    ProgrammeTransferSummary submit() {
      return service.request(
          new ProgrammeTransferService.Request(
              student.getId(),
              source.getId(),
              targetProgrammeId,
              targetVersionId,
              ProgrammeTransferRequest.Kind.INTERNAL_TRANSFER,
              null,
              LocalDate.of(2026, 9, 3),
              Map.of("credits", 120),
              "Student meets the documented programme transfer requirements."),
          UUID.randomUUID());
    }
  }
}
