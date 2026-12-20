package zw.ac.uz.emhare.studentrecords.transfer.api.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Page;
import org.springframework.security.core.Authentication;
import zw.ac.uz.emhare.common.security.EmhareCurrentUser;
import zw.ac.uz.emhare.common.security.EmhareCurrentUserResolver;
import zw.ac.uz.emhare.studentrecords.reporting.registration.RegistrationReportingService;
import zw.ac.uz.emhare.studentrecords.reporting.registration.RegistrationReportingService.ReportRequestSummary;
import zw.ac.uz.emhare.studentrecords.reporting.registration.api.controller.RegistrationReportingController;
import zw.ac.uz.emhare.studentrecords.reporting.registration.domain.model.RegistrationReportRequest.OutputFormat;
import zw.ac.uz.emhare.studentrecords.reporting.registration.domain.model.RegistrationReportType;
import zw.ac.uz.emhare.studentrecords.reporting.registration.infrastructure.persistence.RegistrationOperationalReportRepository.ReportPage;
import zw.ac.uz.emhare.studentrecords.reporting.registration.infrastructure.persistence.RegistrationOperationalReportRepository.ReportScope;
import zw.ac.uz.emhare.studentrecords.transfer.ProgrammeTransferService;
import zw.ac.uz.emhare.studentrecords.transfer.ProgrammeTransferSummary;
import zw.ac.uz.emhare.studentrecords.transfer.domain.model.ProgrammeTransferDecision;
import zw.ac.uz.emhare.studentrecords.transfer.domain.model.ProgrammeTransferRequest;

/**
 * @author Tinashe K
 */
class StudentRecordsWorkflowControllersTest {

  @Test
  void delegatesReportQueriesAndGovernedExportRequests() {
    RegistrationReportingService service = mock(RegistrationReportingService.class);
    UserFixture user = userFixture();
    RegistrationReportingController controller =
        new RegistrationReportingController(service, user.resolver());
    UUID periodId = UUID.randomUUID();
    UUID programmeId = UUID.randomUUID();
    UUID unitId = UUID.randomUUID();
    UUID moduleId = UUID.randomUUID();
    ReportPage reportPage = new ReportPage(List.of("Student"), List.of(), 0, 2, 25);
    when(service.report(
            RegistrationReportType.CLASS_LIST,
            new ReportScope(periodId, programmeId, unitId, moduleId),
            2,
            25,
            Map.of()))
        .thenReturn(reportPage);
    Page<ReportRequestSummary> requests = Page.empty();
    when(service.requests(1, 10)).thenReturn(requests);
    ReportRequestSummary exportSummary = mock(ReportRequestSummary.class);
    var export =
        new RegistrationReportingController.ExportRequest(
            RegistrationReportType.CLASS_LIST,
            OutputFormat.CSV,
            periodId,
            programmeId,
            unitId,
            moduleId);
    when(service.requestExport(
            RegistrationReportType.CLASS_LIST,
            OutputFormat.CSV,
            new ReportScope(periodId, programmeId, unitId, moduleId),
            user.actorId()))
        .thenReturn(exportSummary);

    assertSame(
        reportPage,
        controller.report(
            RegistrationReportType.CLASS_LIST,
            periodId,
            programmeId,
            unitId,
            moduleId,
            2,
            25,
            Map.of()));
    assertSame(requests, controller.requests(1, 10));
    assertSame(exportSummary, controller.requestExport(user.authentication(), export));
  }

  @Test
  void rejectsExportWhenAuthenticationCannotResolveToAnAuditActor() {
    RegistrationReportingController controller =
        new RegistrationReportingController(
            mock(RegistrationReportingService.class), emptyResolver());
    var export =
        new RegistrationReportingController.ExportRequest(
            RegistrationReportType.ENROLMENT, OutputFormat.CSV, null, null, null, null);

    IllegalStateException failure =
        assertThrows(
            IllegalStateException.class,
            () -> controller.requestExport(mock(Authentication.class), export));

    assertEquals("Authenticated user is required.", failure.getMessage());
  }

  @Test
  void delegatesTransferListingEligibilityAndRequestCreation() {
    ProgrammeTransferService service = mock(ProgrammeTransferService.class);
    UserFixture user = userFixture();
    ProgrammeTransferController controller =
        new ProgrammeTransferController(service, user.resolver());
    Page<ProgrammeTransferSummary> page = Page.empty();
    when(service.list(2, 30)).thenReturn(page);
    List<ProgrammeTransferService.EligibleEnrolment> eligible =
        List.of(
            new ProgrammeTransferService.EligibleEnrolment(
                UUID.randomUUID(),
                "R260001",
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                "HCS",
                "Computer Science"));
    when(service.eligibleEnrolments()).thenReturn(eligible);
    ProgrammeTransferSummary summary = mock(ProgrammeTransferSummary.class);
    when(service.request(any(ProgrammeTransferService.Request.class), any(UUID.class)))
        .thenReturn(summary);
    var request =
        new ProgrammeTransferController.Request(
            UUID.randomUUID(),
            UUID.randomUUID(),
            UUID.randomUUID(),
            UUID.randomUUID(),
            ProgrammeTransferRequest.Kind.INTERNAL_TRANSFER,
            "Data Science",
            LocalDate.parse("2026-09-01"),
            Map.of("credits", 120),
            "Documented academic transfer request");

    assertSame(page, controller.list(2, 30));
    assertSame(eligible, controller.eligibleEnrolments());
    assertSame(summary, controller.request(user.authentication(), request));
    verify(service)
        .request(
            new ProgrammeTransferService.Request(
                request.studentId(),
                request.sourceEnrolmentId(),
                request.targetProgrammeId(),
                request.targetProgrammeVersionId(),
                request.transferKind(),
                request.requestedSpecialisation(),
                request.effectiveDate(),
                request.equivalenceEvidence(),
                request.reason()),
            user.actorId());
  }

  @Test
  void delegatesEveryAuthorisedTransferDecisionStage() {
    ProgrammeTransferService service = mock(ProgrammeTransferService.class);
    UserFixture user = userFixture();
    ProgrammeTransferController controller =
        new ProgrammeTransferController(service, user.resolver());
    UUID requestId = UUID.randomUUID();
    ProgrammeTransferSummary summary = mock(ProgrammeTransferSummary.class);
    when(service.decide(any(), any(), any(), any())).thenReturn(summary);
    Map<String, Object> evidence = Map.of("minutes", "FC-2026-08");

    for (ProgrammeTransferDecision.Stage stage :
        List.of(
            ProgrammeTransferDecision.Stage.CURRENT_DEPARTMENT_REVIEW,
            ProgrammeTransferDecision.Stage.TARGET_DEPARTMENT_REVIEW)) {
      assertSame(
          summary,
          controller.decideDepartment(
              user.authentication(),
              requestId,
              new ProgrammeTransferController.StagedDecision(
                  stage, true, "Department supports transfer", evidence)));
    }
    for (ProgrammeTransferDecision.Stage stage :
        List.of(
            ProgrammeTransferDecision.Stage.CURRENT_FACULTY_APPROVAL,
            ProgrammeTransferDecision.Stage.TARGET_FACULTY_APPROVAL)) {
      assertSame(
          summary,
          controller.decideFaculty(
              user.authentication(),
              requestId,
              new ProgrammeTransferController.StagedDecision(
                  stage, true, "Faculty supports transfer", evidence)));
    }
    var decision =
        new ProgrammeTransferController.Decision(true, "Registry evidence verified", evidence);
    assertSame(summary, controller.evaluateCredits(user.authentication(), requestId, decision));
    assertSame(summary, controller.decideFinally(user.authentication(), requestId, decision));

    verify(service)
        .decide(
            requestId,
            ProgrammeTransferDecision.Stage.REGISTRY_CREDIT_EVALUATION,
            new ProgrammeTransferService.Decision(true, decision.reason(), evidence),
            user.actorId());
    verify(service)
        .decide(
            requestId,
            ProgrammeTransferDecision.Stage.REGISTRY_FINAL_APPROVAL,
            new ProgrammeTransferService.Decision(true, decision.reason(), evidence),
            user.actorId());
  }

  @Test
  void rejectsDecisionStagesSentToTheWrongAuthorityAndMissingActors() {
    ProgrammeTransferService service = mock(ProgrammeTransferService.class);
    UserFixture user = userFixture();
    ProgrammeTransferController controller =
        new ProgrammeTransferController(service, user.resolver());
    UUID requestId = UUID.randomUUID();
    var wrongDepartmentStage =
        new ProgrammeTransferController.StagedDecision(
            ProgrammeTransferDecision.Stage.CURRENT_FACULTY_APPROVAL,
            true,
            "Wrong stage authority",
            Map.of());
    var wrongFacultyStage =
        new ProgrammeTransferController.StagedDecision(
            ProgrammeTransferDecision.Stage.CURRENT_DEPARTMENT_REVIEW,
            true,
            "Wrong stage authority",
            Map.of());

    assertThrows(
        IllegalArgumentException.class,
        () -> controller.decideDepartment(user.authentication(), requestId, wrongDepartmentStage));
    assertThrows(
        IllegalArgumentException.class,
        () -> controller.decideFaculty(user.authentication(), requestId, wrongFacultyStage));

    ProgrammeTransferController missingActorController =
        new ProgrammeTransferController(service, emptyResolver());
    var decision =
        new ProgrammeTransferController.Decision(true, "Registry evidence verified", Map.of());
    assertThrows(
        IllegalStateException.class,
        () ->
            missingActorController.decideFinally(mock(Authentication.class), requestId, decision));
  }

  private UserFixture userFixture() {
    EmhareCurrentUserResolver resolver = mock(EmhareCurrentUserResolver.class);
    Authentication authentication = mock(Authentication.class);
    UUID actorId = UUID.randomUUID();
    when(resolver.fromAuthentication(authentication))
        .thenReturn(
            Optional.of(
                new EmhareCurrentUser(
                    UUID.randomUUID(),
                    actorId,
                    "registry@uz.ac.zw",
                    "registry",
                    "Registry Officer",
                    Set.of())));
    return new UserFixture(resolver, authentication, actorId);
  }

  private EmhareCurrentUserResolver emptyResolver() {
    EmhareCurrentUserResolver resolver = mock(EmhareCurrentUserResolver.class);
    when(resolver.fromAuthentication(any())).thenReturn(Optional.empty());
    return resolver;
  }

  private record UserFixture(
      EmhareCurrentUserResolver resolver, Authentication authentication, UUID actorId) {}
}
