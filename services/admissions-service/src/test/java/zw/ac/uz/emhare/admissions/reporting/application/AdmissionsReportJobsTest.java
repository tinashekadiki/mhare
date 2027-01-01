package zw.ac.uz.emhare.admissions.reporting.application;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.*;
import org.junit.jupiter.api.Test;
import zw.ac.uz.emhare.admissions.reporting.infrastructure.persistence.AdmissionsReportSnapshots;
import zw.ac.uz.emhare.admissions.reporting.infrastructure.persistence.AdmissionsReportSnapshots.Job;

class AdmissionsReportJobsTest {
  @Test
  void calculatesAsynchronouslyAndHandlesFailuresWithoutExposingDetails() {
    var storage = mock(AdmissionsReportSnapshots.class);
    var reports = mock(AdmissionsOperationalReportService.class);
    var exports = mock(AdmissionsOperationalReportExportService.class);
    var detailed = mock(AdmissionsDetailedExportService.class);
    var jobs = new AdmissionsReportJobs(storage, reports, exports, detailed);
    var id = UUID.randomUUID();
    var code = AdmissionsReportCode.APPLICATION_DEMAND;
    when(storage.create("me", code, null, AdmissionsPipelineReportQuery.empty()))
        .thenReturn(new Job(id, "QUEUED", null, null));
    when(storage.running(id)).thenReturn(true);
    doThrow(new RuntimeException("personal details"))
        .when(reports)
        .prepare(eq(code), any(), eq(storage), eq(id));
    try {
      assertEquals(id, jobs.prepare("me", code, AdmissionsPipelineReportQuery.empty()).id());
      verify(storage, timeout(1500))
          .fail(eq(id), argThat(message -> !message.contains("personal")));
      assertThrows(
          IllegalArgumentException.class,
          () ->
              jobs.export(
                  "me",
                  AdmissionsReportCode.OFFER_LETTERS,
                  id,
                  AdmissionsDetailedExportFormat.PDF));
    } finally {
      jobs.close();
    }
  }

  @Test
  void exportsSnapshotThroughBoundedWindowsAndRejectsInvalidSources() {
    var storage = mock(AdmissionsReportSnapshots.class);
    var reports = mock(AdmissionsOperationalReportService.class);
    var exporter =
        new AdmissionsOperationalReportExportService(
            reports,
            java.time.Clock.systemUTC(),
            mock(
                zw.ac.uz.emhare.admissions.reporting.infrastructure.persistence
                    .AdmissionsPipelineReportRepository.class),
            Optional.empty());
    var details = mock(AdmissionsDetailedExportService.class);
    var jobs = new AdmissionsReportJobs(storage, reports, exporter, details);
    var id = UUID.randomUUID();
    var origin = UUID.randomUUID();
    var family = AdmissionsReportCode.APPLICATION_DEMAND;
    var format = AdmissionsDetailedExportFormat.XLSX;
    var first =
        new AdmissionsOperationalReport.Results(
            new AdmissionsReportCatalogueService().require(family),
            java.time.Instant.now(),
            List.of(),
            List.of(new AdmissionsOperationalReport.Column("programme", "Programme")),
            java.util.Collections.nCopies(100, List.of("HCS")),
            List.of(),
            List.of(),
            101);
    var second =
        new AdmissionsOperationalReport.Results(
            first.definition(),
            first.generatedAt(),
            first.metrics(),
            first.columns(),
            List.of(List.of("HACC")),
            List.of(),
            List.of(),
            101);
    when(storage.status(origin, "owner", family))
        .thenReturn(
            new Job(origin, "RUNNING", null, null),
            new Job(origin, "SUCCEEDED", "PDF", null),
            new Job(origin, "SUCCEEDED", null, null));
    when(storage.create("owner", family, "XLSX")).thenReturn(new Job(id, "QUEUED", "XLSX", null));
    when(storage.running(id)).thenReturn(true);
    when(storage.page(origin, "owner", family, Map.of("size", "100"))).thenReturn(first);
    when(storage.page(origin, "owner", family, Map.of("size", "100", "page", "1")))
        .thenReturn(second);
    try {
      assertThrows(
          IllegalArgumentException.class,
          () ->
              jobs.export(
                  "owner",
                  AdmissionsReportCode.OFFER_LETTERS,
                  origin,
                  AdmissionsDetailedExportFormat.CSV));
      assertThrows(
          IllegalArgumentException.class, () -> jobs.export("owner", family, origin, format));
      assertThrows(
          IllegalArgumentException.class, () -> jobs.export("owner", family, origin, format));
      assertEquals(id, jobs.export("owner", family, origin, format).id());
      verify(storage, timeout(8000)).saveFile(eq(id), argThat(file -> file.content().length > 100));
      verify(storage).page(origin, "owner", family, Map.of("size", "100", "page", "1"));
      var csvId = UUID.randomUUID();
      when(storage.create("owner", family, "CSV"))
          .thenReturn(new Job(csvId, "QUEUED", "CSV", null));
      when(storage.running(csvId)).thenReturn(true);
      assertEquals(
          csvId, jobs.export("owner", family, origin, AdmissionsDetailedExportFormat.CSV).id());
      verify(storage, timeout(8000))
          .saveFile(
              eq(csvId),
              argThat(
                  file ->
                      file.fileName().endsWith(".csv")
                          && new String(file.content(), java.nio.charset.StandardCharsets.UTF_8)
                              .contains("HACC")));
      var detailedId = UUID.randomUUID();
      when(storage.create("owner", AdmissionsReportCode.APPLICANT_REGISTERS, "D_XLSX"))
          .thenReturn(new Job(detailedId, "QUEUED", "D_XLSX", null));
      when(storage.running(detailedId)).thenReturn(true, false);
      when(details.export(any(), any()))
          .thenThrow(new AdmissionsReportJobs.ExportCapacityExceeded("limit"));
      jobs.detailed("owner", AdmissionsPipelineReportQuery.empty(), format);
      verify(storage, timeout(1000)).fail(detailedId, "limit");
      jobs.detailed("owner", AdmissionsPipelineReportQuery.empty(), format);
      verify(storage, timeout(1000).times(2)).running(detailedId);
      verify(details, times(1)).export(any(), any());
      jobs.prune();
      verify(storage).prune();
      AdmissionsReportJobs.checkLimit(AdmissionsDetailedExportFormat.PDF, 5000);
      assertThrows(
          AdmissionsReportJobs.ExportCapacityExceeded.class,
          () -> AdmissionsReportJobs.checkLimit(AdmissionsDetailedExportFormat.PDF, 5001));
    } finally {
      jobs.close();
    }
    assertThrows(
        org.springframework.web.server.ResponseStatusException.class,
        () -> jobs.export("owner", family, origin, format));
  }

  @Test
  void fileBudgetRejectsOversizedWritesBeforeAllocatingTheirBuffer() {
    var out = new ReportOutput(5);
    out.write(1);
    out.write(new byte[] {1, 2, 3, 4}, 0, 4);
    assertEquals(5, out.size());
    assertThrows(AdmissionsReportJobs.ExportCapacityExceeded.class, () -> out.write(2));
    assertThrows(
        AdmissionsReportJobs.ExportCapacityExceeded.class, () -> out.write(new byte[] {1}, 0, 1));
    assertEquals(5, out.size());
  }

  @Test
  void shutdownFinishesActiveWorkAndDeclinesNewJobs() {
    var store = mock(AdmissionsReportSnapshots.class);
    var service = mock(AdmissionsOperationalReportService.class);
    var jobs = new AdmissionsReportJobs(store, service, null, null);
    var query = AdmissionsPipelineReportQuery.empty();
    var code = AdmissionsReportCode.APPLICATION_DEMAND;
    var id = UUID.randomUUID();
    when(store.create("me", code, null, AdmissionsPipelineReportQuery.empty()))
        .thenReturn(new Job(id, "QUEUED", null, null));
    when(store.running(id)).thenReturn(true);
    jobs.prepare("me", code, query);
    jobs.close();
    verify(service).prepare(code, query, store, id);
    assertThrows(
        org.springframework.web.server.ResponseStatusException.class,
        () -> jobs.prepare("me", code, query));
  }

  @Test
  void interruptionMarksAnUnstartedTaskAsFailed() throws Exception {
    var store = mock(AdmissionsReportSnapshots.class);
    var reports = mock(AdmissionsOperationalReportService.class);
    var jobs = new AdmissionsReportJobs(store, reports, null, null);
    var code = AdmissionsReportCode.APPLICATION_DEMAND;
    var running = UUID.randomUUID();
    var waiting = UUID.randomUUID();
    when(store.create("owner", code, null, AdmissionsPipelineReportQuery.empty()))
        .thenReturn(new Job(running, "QUEUED", null, null), new Job(waiting, "QUEUED", null, null));
    when(store.running(running)).thenReturn(true);
    var started = new java.util.concurrent.CountDownLatch(1);
    var hold = new java.util.concurrent.CountDownLatch(1);
    doAnswer(
            invocation -> {
              started.countDown();
              try {
                hold.await(3, java.util.concurrent.TimeUnit.SECONDS);
              } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
              }
              return null;
            })
        .when(reports)
        .prepare(eq(code), any(), eq(store), eq(running));
    try {
      jobs.prepare("owner", code, AdmissionsPipelineReportQuery.empty());
      assertTrue(started.await(2, java.util.concurrent.TimeUnit.SECONDS));
      jobs.prepare("owner", code, AdmissionsPipelineReportQuery.empty());
      Thread.currentThread().interrupt();
      jobs.close();
      assertTrue(Thread.interrupted());
      verify(store).fail(eq(waiting), contains("interrupted"));
    } finally {
      Thread.interrupted();
      hold.countDown();
      jobs.close();
    }
  }
}
