package zw.ac.uz.emhare.admissions.reporting.api.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import zw.ac.uz.emhare.admissions.reporting.api.model.AdmissionsPipelineReportResponse;
import zw.ac.uz.emhare.admissions.reporting.application.AdmissionsDetailedExport;
import zw.ac.uz.emhare.admissions.reporting.application.AdmissionsDetailedExportFormat;
import zw.ac.uz.emhare.admissions.reporting.application.AdmissionsOperationalReportExportService;
import zw.ac.uz.emhare.admissions.reporting.application.AdmissionsOperationalReportService;
import zw.ac.uz.emhare.admissions.reporting.application.AdmissionsPipelineFilterOptions;
import zw.ac.uz.emhare.admissions.reporting.application.AdmissionsPipelineReport;
import zw.ac.uz.emhare.admissions.reporting.application.AdmissionsPipelineReportQuery;
import zw.ac.uz.emhare.admissions.reporting.application.AdmissionsPipelineReportService;
import zw.ac.uz.emhare.admissions.reporting.application.AdmissionsReportCatalogueService;
import zw.ac.uz.emhare.admissions.reporting.application.AdmissionsReportCode;
import zw.ac.uz.emhare.admissions.reporting.application.AdmissionsReportJobs;
import zw.ac.uz.emhare.admissions.reporting.infrastructure.persistence.AdmissionsReportSnapshots;
import zw.ac.uz.emhare.admissions.reporting.infrastructure.persistence.AdmissionsReportSnapshots.Job;
import zw.ac.uz.emhare.common.web.EmhareApiExceptionHandler;

/**
 * @author Tinashe K
 */
@ExtendWith(MockitoExtension.class)
class AdmissionsReportControllerTest {

  @Mock private AdmissionsPipelineReportService pipelineReportService;

  @Mock private AdmissionsReportJobs jobs;
  @Mock private AdmissionsReportSnapshots snapshots;

  @Mock private AdmissionsReportCatalogueService reportCatalogueService;

  @Mock private AdmissionsOperationalReportService operationalReportService;

  @Mock private AdmissionsOperationalReportExportService operationalReportExportService;

  @EnableMethodSecurity
  static class ReportSecurity {}

  @Test
  void historyAndStatusRoutesEnforceReportSpecificPermissionsBeforeAccessingStorage()
      throws Exception {
    try (var context = new AnnotationConfigApplicationContext()) {
      context.register(ReportSecurity.class, AdmissionsReportCatalogueService.class);
      context.registerBean(
          AdmissionsReportController.class,
          () ->
              new AdmissionsReportController(
                  pipelineReportService,
                  context.getBean(AdmissionsReportCatalogueService.class),
                  snapshots,
                  jobs));
      context.refresh();
      var mvc =
          MockMvcBuilders.standaloneSetup(context.getBean(AdmissionsReportController.class))
              .setControllerAdvice(new EmhareApiExceptionHandler())
              .build();
      var reader =
          new TestingAuthenticationToken(
              "staff", null, "PERM_ADMISSIONS_REPORT_APPLICATION_DEMAND_READ");
      String path = "/api/admissions/reports";
      var id = UUID.randomUUID();
      var denied = new TestingAuthenticationToken("staff", null, "PERM_ADMISSIONS_REPORT_EXPORT");
      SecurityContextHolder.getContext().setAuthentication(denied);
      mvc.perform(get(path + "/jobs").principal(denied)).andExpect(status().isForbidden());
      SecurityContextHolder.getContext().setAuthentication(reader);
      mvc.perform(get(path + "/APPLICANT_REGISTERS/jobs/{id}", id).principal(reader))
          .andExpect(status().isForbidden());
      mvc.perform(get(path + "/APPLICATION_DEMAND/jobs/{id}/file", id).principal(reader))
          .andExpect(status().isForbidden());
      org.mockito.Mockito.verifyNoInteractions(snapshots);
      var permitted = context.getBean(AdmissionsReportCatalogueService.class).catalogueFor(reader);
      when(snapshots.history("staff", permitted, java.util.Set.of(), 0, 10, ""))
          .thenReturn(new AdmissionsReportSnapshots.TaskPage(List.of(), 0, 0));
      mvc.perform(get(path + "/jobs").principal(reader))
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.totalElements").value(0))
          .andExpect(header().string("Cache-Control", "no-store"));
    } finally {
      SecurityContextHolder.clearContext();
    }
  }

  @Test
  void pipelineSummary_shouldMapFiltersAndEveryPublicReportingDimension() {
    UUID intakeId = UUID.randomUUID();
    UUID programmeId = UUID.randomUUID();
    UUID applicationTypeId = UUID.randomUUID();
    AdmissionsPipelineReport.DimensionCount dimension =
        new AdmissionsPipelineReport.DimensionCount("LOCAL", 2);
    AdmissionsPipelineReport.RankedChoiceCount rank =
        new AdmissionsPipelineReport.RankedChoiceCount(1, 2, 2);
    AdmissionsPipelineReport report =
        new AdmissionsPipelineReport(
            Instant.parse("2026-08-13T16:00:00Z"),
            2,
            2,
            List.of(dimension),
            List.of(dimension),
            List.of(dimension),
            List.of(dimension),
            List.of(rank),
            List.of(
                new AdmissionsPipelineReport.IntakeStatistic(
                    intakeId,
                    "AUG-2026",
                    "August 2026",
                    2,
                    2,
                    List.of(dimension),
                    List.of(dimension),
                    List.of(dimension),
                    List.of(rank))),
            List.of(
                new AdmissionsPipelineReport.ProgrammeStatistic(
                    programmeId,
                    "HCS",
                    "Computer Science",
                    "Science Faculty",
                    2,
                    2,
                    2,
                    List.of(dimension),
                    List.of(dimension),
                    List.of(dimension),
                    List.of(rank))),
            new AdmissionsPipelineFilterOptions(
                List.of(
                    new AdmissionsPipelineReport.FilterOption(
                        intakeId.toString(), "AUG-2026", "August 2026")),
                List.of(
                    new AdmissionsPipelineReport.FilterOption(
                        applicationTypeId.toString(), "UNDERGRAD", "Undergraduate")),
                List.of(
                    new AdmissionsPipelineReport.FilterOption(
                        programmeId.toString(), "HCS", "Computer Science")),
                List.of(new AdmissionsPipelineReport.FilterOption("LOCAL", "LOCAL", "Local")),
                List.of(new AdmissionsPipelineReport.FilterOption("FEMALE", "FEMALE", "Female"))));
    when(pipelineReportService.dashboard(org.mockito.ArgumentMatchers.any())).thenReturn(report);
    AdmissionsReportController controller =
        new AdmissionsReportController(
            pipelineReportService, reportCatalogueService, snapshots, jobs);

    AdmissionsPipelineReportResponse response =
        controller.pipelineSummary(intakeId, programmeId, applicationTypeId, " local ", " female ");

    assertEquals(2, response.totalApplications());
    assertEquals("AUG-2026", response.intakeStatistics().getFirst().intakeCode());
    assertEquals("HCS", response.programmeStatistics().getFirst().programmeCode());
    assertEquals("LOCAL", response.filterOptions().categories().getFirst().code());
    assertEquals(2, response.rankedChoiceCounts().getFirst().choices());
    ArgumentCaptor<AdmissionsPipelineReportQuery> queryCaptor =
        ArgumentCaptor.forClass(AdmissionsPipelineReportQuery.class);
    verify(pipelineReportService).dashboard(queryCaptor.capture());
    assertEquals(intakeId, queryCaptor.getValue().intakeId());
    assertEquals(programmeId, queryCaptor.getValue().programmeId());
    assertEquals(applicationTypeId, queryCaptor.getValue().applicationTypeId());
    assertEquals("LOCAL", queryCaptor.getValue().categoryCode());
    assertEquals("FEMALE", queryCaptor.getValue().genderCode());
  }

  @Test
  void jobsKeepOwnerAndReportScopeAndRevalidateDownloads() {
    var controller =
        new AdmissionsReportController(
            pipelineReportService, reportCatalogueService, snapshots, jobs);
    var reader =
        new org.springframework.security.authentication.TestingAuthenticationToken(
            "owner",
            null,
            "PERM_ADMISSIONS_REPORT_APPLICATION_DEMAND_READ",
            "PERM_ADMISSIONS_REPORT_EXPORT");
    var code = AdmissionsReportCode.APPLICATION_DEMAND;
    var id = UUID.randomUUID();
    var query = AdmissionsPipelineReportQuery.of(null, null, null, "LOCAL", "FEMALE");
    var job = new Job(id, "QUEUED", null, null);
    when(jobs.prepare("owner", code, query)).thenReturn(job);
    when(jobs.detailed("owner", query, AdmissionsDetailedExportFormat.XLSX)).thenReturn(job);
    when(jobs.export("owner", code, id, AdmissionsDetailedExportFormat.PDF)).thenReturn(job);
    when(snapshots.status(id, "owner", code)).thenReturn(job);
    assertEquals(
        job,
        controller
            .start(reader, code, null, null, null, " local ", null, null, " female ", null, null)
            .getBody());
    assertEquals(
        job,
        controller
            .detailedExport(reader, null, null, null, " local ", " female ", null, null, "xlsx")
            .getBody());
    var idUnit = UUID.randomUUID();
    var scope =
        new AdmissionsPipelineReportQuery.AcademicUnitScope(
            List.of(idUnit), false, "Science", List.of(idUnit));
    var status = zw.ac.uz.emhare.admissions.domain.model.ApplicationStatus.SUBMITTED;
    when(pipelineReportService.unitScope(idUnit)).thenReturn(scope);
    var register = AdmissionsReportCode.APPLICANT_REGISTERS;
    controller.start(
        reader, register, null, null, null, "local", idUnit, status, "female", null, null);
    verify(jobs).prepare("owner", register, query.forRegister(scope, status));
    controller.detailedExport(reader, null, null, null, "local", "female", idUnit, status, "pdf");
    verify(jobs)
        .detailed("owner", query.forRegister(scope, status), AdmissionsDetailedExportFormat.PDF);
    org.junit.jupiter.api.Assertions.assertThrows(
        IllegalArgumentException.class,
        () ->
            controller.start(reader, code, null, null, null, null, idUnit, null, null, null, null));
    org.junit.jupiter.api.Assertions.assertThrows(
        IllegalArgumentException.class,
        () ->
            controller.start(reader, code, null, null, null, null, null, status, null, null, null));
    var from = java.time.LocalDate.of(2027, 1, 1);
    var to = java.time.LocalDate.of(2027, 1, 31);
    org.junit.jupiter.api.Assertions.assertThrows(
        IllegalArgumentException.class,
        () -> controller.start(reader, code, null, null, null, null, null, null, null, from, null));
    var payments = AdmissionsReportCode.PAYMENTS_RECEIVED;
    controller.start(reader, payments, null, null, null, "local", idUnit, null, "female", from, to);
    verify(jobs).prepare("owner", payments, query.forRegister(scope, null).paidBetween(from, to));
    org.junit.jupiter.api.Assertions.assertThrows(
        IllegalArgumentException.class,
        () ->
            controller.start(
                reader, payments, null, null, null, null, null, status, null, null, null));
    org.junit.jupiter.api.Assertions.assertThrows(
        IllegalArgumentException.class,
        () ->
            controller.start(reader, payments, null, null, null, null, null, null, null, to, from));
    assertEquals(job, controller.export(reader, code, id, "pdf").getBody());
    assertEquals(job, controller.status(reader, code, id).getBody());
    var preview = new Job(id, "SUCCEEDED", "RUN", null, query);
    when(snapshots.status(id, "owner", code)).thenReturn(preview);
    assertEquals(preview, controller.status(reader, code, id).getBody());
    var params = java.util.Map.of("page", "3");
    controller.page(reader, code, id, params);
    verify(snapshots).page(id, "owner", code, params);
    when(reportCatalogueService.catalogueFor(reader)).thenReturn(List.of());
    assertEquals(List.of(), controller.catalogue(reader));
    byte[] content = {3, 4};
    when(snapshots.file(id, "owner", code))
        .thenReturn(new AdmissionsDetailedExport(content, "application/pdf", "analysis.pdf"));
    when(snapshots.status(id, "owner", code)).thenReturn(new Job(id, "SUCCEEDED", "PDF", null));
    var response = controller.download(reader, code, id);
    assertEquals(content, response.getBody());
    assertEquals("application/pdf", response.getHeaders().getContentType().toString());
    assertEquals(
        "attachment; filename=\"analysis.pdf\"",
        response.getHeaders().getFirst(HttpHeaders.CONTENT_DISPOSITION));
    assertEquals("no-store", response.getHeaders().getFirst(HttpHeaders.CACHE_CONTROL));
    when(snapshots.status(id, "owner", code)).thenReturn(new Job(id, "SUCCEEDED", "CSV", null));
    when(snapshots.file(id, "owner", code))
        .thenReturn(
            new AdmissionsDetailedExport(content, "text/csv;charset=UTF-8", "analysis.csv"));
    assertEquals(
        "text/csv;charset=UTF-8",
        controller.download(reader, code, id).getHeaders().getContentType().toString());
    when(snapshots.status(id, "owner", code)).thenReturn(new Job(id, "SUCCEEDED", "D_PDF", null));
    org.junit.jupiter.api.Assertions.assertThrows(
        org.springframework.security.access.AccessDeniedException.class,
        () -> controller.download(reader, code, id));
  }
}
