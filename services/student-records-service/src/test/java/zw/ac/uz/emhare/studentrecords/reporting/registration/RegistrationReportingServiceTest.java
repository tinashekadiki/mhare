package zw.ac.uz.emhare.studentrecords.reporting.registration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;
import zw.ac.uz.emhare.studentrecords.integration.StudentRecordsIntegrationOutboxService;
import zw.ac.uz.emhare.studentrecords.integration.http.AcademicSetupRegistrationHttpService;
import zw.ac.uz.emhare.studentrecords.integration.http.AcademicSetupRegistrationHttpService.*;
import zw.ac.uz.emhare.studentrecords.reporting.registration.domain.model.RegistrationReportRequest;
import zw.ac.uz.emhare.studentrecords.reporting.registration.domain.model.RegistrationReportRequest.OutputFormat;
import zw.ac.uz.emhare.studentrecords.reporting.registration.domain.model.RegistrationReportType;
import zw.ac.uz.emhare.studentrecords.reporting.registration.infrastructure.persistence.RegistrationOperationalReportRepository;
import zw.ac.uz.emhare.studentrecords.reporting.registration.infrastructure.persistence.RegistrationOperationalReportRepository.ReportPage;
import zw.ac.uz.emhare.studentrecords.reporting.registration.infrastructure.persistence.RegistrationOperationalReportRepository.ReportScope;
import zw.ac.uz.emhare.studentrecords.reporting.registration.infrastructure.persistence.RegistrationReportRequestRepository;

/**
 * @author Tinashe K
 */
class RegistrationReportingServiceTest {
  private static final Instant NOW = Instant.parse("2027-02-01T10:00:00Z");
  private RegistrationOperationalReportRepository reports;
  private RegistrationReportRequestRepository requests;
  private StudentRecordsIntegrationOutboxService outbox;
  private ObjectMapper objectMapper;
  private RegistrationReportingService service;

  @BeforeEach
  void setUp() {
    reports = mock(RegistrationOperationalReportRepository.class);
    requests = mock(RegistrationReportRequestRepository.class);
    outbox = mock(StudentRecordsIntegrationOutboxService.class);
    objectMapper = mock(ObjectMapper.class);
    service =
        new RegistrationReportingService(
            reports, requests, outbox, objectMapper, Clock.fixed(NOW, ZoneOffset.UTC));
    when(requests.saveAndFlush(any(RegistrationReportRequest.class)))
        .thenAnswer(
            invocation -> {
              RegistrationReportRequest request = invocation.getArgument(0);
              ReflectionTestUtils.setField(request, "id", UUID.randomUUID());
              return request;
            });
  }

  @Test
  void storesProgrammeAndResolvedUnitTreeAndRejectsCycles() throws Exception {
    var api = mock(AcademicSetupRegistrationHttpService.class);
    var mapper = new tools.jackson.databind.json.JsonMapper();
    var target =
        new RegistrationReportingService(
            reports, requests, outbox, mapper, Clock.fixed(NOW, ZoneOffset.UTC));
    ReflectionTestUtils.setField(target, "academic", api);
    var department = UUID.randomUUID();
    var faculty = UUID.randomUUID();
    var programme = UUID.randomUUID();
    var filter = new ReportScope(null, programme, department, null);
    var jwt =
        org.springframework.security.oauth2.jwt.Jwt.withTokenValue("token")
            .subject(UUID.randomUUID().toString())
            .header("alg", "none")
            .build();
    var context = org.springframework.security.core.context.SecurityContextHolder.getContext();
    var previous = context.getAuthentication();
    try {
      context.setAuthentication(
          new org.springframework.security.oauth2.server.resource.authentication
              .JwtAuthenticationToken(jwt));
      when(api.reportOptions("Bearer token", "academicUnits", department))
          .thenReturn(
              new Options(List.of(new ReportOption(department, faculty, "CS", "Computing"))));
      when(api.reportOptions("Bearer token", "academicUnits", faculty))
          .thenReturn(new Options(List.of(new ReportOption(faculty, null, "SCI", "Science"))));
      when(api.reportOptions("Bearer token", "programmes", programme))
          .thenReturn(
              new Options(
                  List.of(new ReportOption(programme, department, "HCS", "Computer Science"))));
      var result =
          target.requestExport(
              RegistrationReportType.ENROLMENT, OutputFormat.PDF, filter, UUID.randomUUID());
      var labels = mapper.readTree(result.scopeJson()).get("labels");
      assertEquals("Science > Computing", labels.path("academicUnitId").asString());
      assertEquals("HCS · Computer Science", labels.path("programmeId").asString());
      assertEquals(filter, mapper.readValue(result.scopeJson(), ReportScope.class));
      when(api.reportOptions("Bearer token", "academicUnits", faculty))
          .thenReturn(
              new Options(List.of(new ReportOption(faculty, department, "SCI", "Science"))));
      assertThrows(
          IllegalArgumentException.class,
          () ->
              target.requestExport(
                  RegistrationReportType.ENROLMENT, OutputFormat.PDF, filter, UUID.randomUUID()));
      when(api.reportOptions("Bearer token", "academicUnits", faculty))
          .thenReturn(new Options(List.of()));
      assertThrows(
          IllegalArgumentException.class,
          () ->
              target.requestExport(
                  RegistrationReportType.ENROLMENT, OutputFormat.PDF, filter, UUID.randomUUID()));
    } finally {
      context.setAuthentication(previous);
    }
  }

  @Test
  void readsProgressOnlyForTheRequestOwner() {
    var request = reportRequest();
    var id = request.getId();
    var actor = request.getRequestedByUserId();
    when(requests.findByIdAndRequestedByUserId(id, actor)).thenReturn(Optional.of(request));
    assertEquals(request.getStatus(), service.job(actor, id).status());
    assertThrows(IllegalArgumentException.class, () -> service.job(UUID.randomUUID(), id));
  }

  @Test
  void reportAndRequests_shouldBoundPageSizesAndReturnSummaries() {
    ReportScope scope = scope();
    ReportPage reportPage =
        new ReportPage(
            List.of("Student number"), List.of(Map.of("Student number", "R1")), 1, 0, 100);
    when(reports.query(RegistrationReportType.ENROLMENT, scope, 2, 100, Map.of()))
        .thenReturn(reportPage);
    RegistrationReportRequest request = reportRequest();
    var reader = org.mockito.Mockito.mock(zw.ac.uz.emhare.common.persistence.RegisterReader.class);
    service.setRegisterReader(reader);
    when(reader.read(
            org.mockito.ArgumentMatchers.eq(RegistrationReportRequest.class),
            org.mockito.ArgumentMatchers.anyString(),
            org.mockito.ArgumentMatchers.anyMap(),
            org.mockito.ArgumentMatchers.anyMap(),
            org.mockito.ArgumentMatchers.anyString(),
            org.mockito.ArgumentMatchers.anyMap(),
            org.mockito.ArgumentMatchers.eq(PageRequest.of(1, 100))))
        .thenReturn(new PageImpl<>(List.of(request), PageRequest.of(1, 100), 101));

    assertEquals(
        reportPage, service.report(RegistrationReportType.ENROLMENT, scope, 2, 100, Map.of()));
    var actor = request.getRequestedByUserId();
    var requestPage = service.requests(actor, 1, 100, Map.of());
    when(requests.activeCount(actor)).thenReturn(3L);
    var page = service.jobs(actor, 1, 100, "PDF");
    assertEquals(3, page.activeCount());
    assertEquals(101, page.totalElements());
    assertEquals(request.getId(), page.items().getFirst().id());
    verify(reader)
        .read(
            eq(RegistrationReportRequest.class),
            org.mockito.ArgumentMatchers.contains("r.requestedByUserId = :actor"),
            eq(Map.of("actor", actor)),
            any(),
            any(),
            eq(Map.of("search", "PDF")),
            any());
    assertEquals(101, requestPage.getTotalElements());
    assertEquals(
        RegistrationReportRequest.Status.REQUESTED, requestPage.getContent().getFirst().status());
  }

  @Test
  void requestExport_shouldPersistSnapshotAndEnqueueDocumentGeneration() throws JacksonException {
    ReportScope scope = scope();
    ReportPage snapshot =
        new ReportPage(
            List.of("Module code"), List.of(Map.of("Module code", "CSC101")), 1, 0, 10_000);
    when(reports.query(RegistrationReportType.CLASS_LIST, scope, 0, 10_000)).thenReturn(snapshot);
    when(objectMapper.writeValueAsString(scope)).thenReturn("{\"moduleId\":\"selected\"}");

    var result =
        service.requestExport(
            RegistrationReportType.CLASS_LIST, OutputFormat.PDF, scope, UUID.randomUUID());

    assertEquals(RegistrationReportRequest.Status.REQUESTED, result.status());
    assertEquals("{\"moduleId\":\"selected\"}", result.scopeJson());
    org.mockito.Mockito.verifyNoInteractions(reports, outbox);
    var request = reportRequest();
    ReflectionTestUtils.setField(request, "reportType", RegistrationReportType.CLASS_LIST);
    when(requests.lockPending(request.getId())).thenReturn(Optional.of(request));
    when(objectMapper.readValue("{}", ReportScope.class)).thenReturn(scope);
    service.prepare(request.getId());
    assertEquals(RegistrationReportRequest.Status.GENERATING, request.getStatus());
    verify(outbox)
        .enqueueRegistrationReportRequested(
            any(RegistrationReportRequest.class), eq(snapshot.columns()), eq(snapshot.rows()));
  }

  @Test
  void requestExport_shouldRejectUnboundedExportsAndInvalidScopes() throws JacksonException {
    ReportScope scope = scope();
    when(reports.query(RegistrationReportType.ENROLMENT, scope, 0, 10_000))
        .thenReturn(new ReportPage(List.of(), List.of(), 10_001, 0, 10_000));
    var request = reportRequest();
    when(requests.lockPending(request.getId())).thenReturn(Optional.of(request));
    when(objectMapper.readValue("{}", ReportScope.class)).thenReturn(scope);
    service.prepare(request.getId());
    assertEquals(RegistrationReportRequest.Status.FAILED, request.getStatus());
    assertEquals(
        "Export exceeds 10,000 rows. Narrow the academic period, programme, unit, or Module scope.",
        request.getFailureReason());
    org.mockito.Mockito.verifyNoInteractions(outbox);

    when(objectMapper.writeValueAsString(scope)).thenThrow(mock(JacksonException.class));
    assertEquals(
        "Registration report scope is invalid.",
        assertThrows(
                IllegalArgumentException.class,
                () ->
                    service.requestExport(
                        RegistrationReportType.ENROLMENT,
                        OutputFormat.CSV,
                        scope,
                        UUID.randomUUID()))
            .getMessage());
  }

  @Test
  void complete_shouldRecordStoredDocumentOrFailureAndRejectMissingRequests() {
    RegistrationReportRequest stored = reportRequest();
    RegistrationReportRequest failed = reportRequest();
    when(requests.findById(stored.getId())).thenReturn(Optional.of(stored));
    when(requests.findById(failed.getId())).thenReturn(Optional.of(failed));
    UUID documentId = UUID.randomUUID();

    service.complete(stored.getId(), documentId, true, null);
    service.complete(failed.getId(), null, false, "Document rendering failed.");

    assertEquals(RegistrationReportRequest.Status.COMPLETED, stored.getStatus());
    assertEquals(documentId, stored.getGeneratedDocumentId());
    assertEquals(NOW, stored.getCompletedAt());
    assertEquals(RegistrationReportRequest.Status.FAILED, failed.getStatus());
    assertEquals("Document rendering failed.", failed.getFailureReason());

    assertEquals(
        "Registration report request was not found.",
        assertThrows(
                IllegalArgumentException.class,
                () -> service.complete(UUID.randomUUID(), documentId, true, null))
            .getMessage());
  }

  @Test
  void claimsOnlyPendingWorkAndRecordsSnapshotFailures() {
    var request = reportRequest();
    var worker = new RegistrationSnapshotWorker(requests, service);
    var pending = mock(RegistrationReportRequestRepository.PendingSnapshot.class);
    when(pending.getActor()).thenReturn(request.getRequestedByUserId());
    when(pending.getId()).thenReturn(request.getId());
    when(requests.nextPending())
        .thenReturn(Optional.empty(), Optional.of(pending), Optional.of(pending));
    when(requests.lockPending(request.getId())).thenReturn(Optional.empty(), Optional.of(request));
    when(objectMapper.readValue("{}", ReportScope.class))
        .thenThrow(new IllegalStateException("private failure"));
    worker.run();
    worker.run();
    worker.run();
    assertEquals(RegistrationReportRequest.Status.FAILED, request.getStatus());
    assertEquals(
        "The report could not be prepared. Check the scope and request a new export.",
        request.getFailureReason());
    org.mockito.Mockito.verifyNoInteractions(outbox);
  }

  private static ReportScope scope() {
    return new ReportScope(
        UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());
  }

  private static RegistrationReportRequest reportRequest() {
    RegistrationReportRequest request =
        new RegistrationReportRequest(
            RegistrationReportType.ENROLMENT,
            OutputFormat.XLSX,
            "{}",
            UUID.randomUUID(),
            NOW.minusSeconds(60));
    ReflectionTestUtils.setField(request, "id", UUID.randomUUID());
    return request;
  }
}
