package zw.ac.uz.emhare.admissions.reporting.application;

import jakarta.annotation.PreDestroy;
import java.util.*;
import java.util.concurrent.*;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.concurrent.DelegatingSecurityContextRunnable;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import zw.ac.uz.emhare.admissions.reporting.infrastructure.persistence.AdmissionsReportSnapshots;
import zw.ac.uz.emhare.admissions.reporting.infrastructure.persistence.AdmissionsReportSnapshots.Job;
import zw.ac.uz.emhare.common.support.SupportEvents;

/**
 * One heavy renderer per instance. Security credentials live only in the bounded work queue.
 *
 * @author Tinashe K
 */
@Service
public class AdmissionsReportJobs {
  private final Set<UUID> submitted = ConcurrentHashMap.newKeySet();
  private final ThreadPoolExecutor workers =
      new ThreadPoolExecutor(
          1,
          1,
          0,
          TimeUnit.SECONDS,
          new ArrayBlockingQueue<>(8),
          Thread.ofPlatform().daemon().name("admissions-reports-", 0).factory());
  private final AdmissionsReportSnapshots snapshots;
  private final AdmissionsOperationalReportService reports;
  private final AdmissionsOperationalReportExportService exports;
  private final AdmissionsDetailedExportService details;

  public AdmissionsReportJobs(
      AdmissionsReportSnapshots snapshots,
      AdmissionsOperationalReportService reports,
      AdmissionsOperationalReportExportService exports,
      AdmissionsDetailedExportService details) {
    this.snapshots = snapshots;
    this.reports = reports;
    this.exports = exports;
    this.details = details;
  }

  @Scheduled(fixedDelay = 60000)
  public void prune() {
    snapshots.prune();
  }

  @org.springframework.context.event.EventListener(
      org.springframework.context.event.ContextClosedEvent.class)
  public void stopAccepting() {
    workers.shutdown();
  }

  @PreDestroy
  public void close() {
    stopAccepting();
    try {
      if (workers.awaitTermination(90, TimeUnit.SECONDS)) return;
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
    }
    workers.shutdownNow();
    for (var id : submitted)
      snapshots.fail(id, "Processing was interrupted. Run the report again.");
  }

  private Job schedule(Job job, Runnable action) {
    submitted.add(job.id());
    SupportEvents.job("admissions.report", job.id(), "QUEUED", null);
    try {
      workers.execute(
          new DelegatingSecurityContextRunnable(
              SupportEvents.correlated(
                  () -> {
                    try {
                      if (snapshots.running(job.id())) {
                        SupportEvents.job("admissions.report", job.id(), "RUNNING", null);
                        action.run();
                        SupportEvents.job("admissions.report", job.id(), "FINISHED", null);
                      }
                    } catch (RuntimeException problem) {
                      SupportEvents.job("admissions.report", job.id(), "FAILED", problem);
                      snapshots.fail(
                          job.id(),
                          problem instanceof ExportCapacityExceeded
                              ? problem.getMessage()
                              : "Processing failed. Refresh the report or narrow the filters and"
                                  + " try again.");
                    } finally {
                      submitted.remove(job.id());
                    }
                  })));
    } catch (RejectedExecutionException problem) {
      submitted.remove(job.id());
      SupportEvents.job("admissions.report", job.id(), "REJECTED", problem);
      snapshots.fail(job.id(), "The report queue is busy. Try again shortly.");
      throw new ResponseStatusException(
          HttpStatus.TOO_MANY_REQUESTS, "The report queue is busy. Try again shortly.");
    }
    return job;
  }

  public Job prepare(String owner, AdmissionsReportCode code, AdmissionsPipelineReportQuery query) {
    var job = snapshots.create(owner, code, null, query);
    return schedule(job, () -> reports.prepare(code, query, snapshots, job.id()));
  }

  public Job export(
      String owner,
      AdmissionsReportCode code,
      UUID reportId,
      AdmissionsDetailedExportFormat format) {
    if (code == AdmissionsReportCode.OFFER_LETTERS)
      throw new IllegalArgumentException("Export format unavailable for this report.");
    var source = snapshots.status(reportId, owner, code);
    if (!source.state().equals("SUCCEEDED") || source.format() != null)
      throw new IllegalArgumentException("Select a completed report.");
    var job = snapshots.create(owner, code, format.name());
    return schedule(
        job,
        () -> {
          var first = snapshots.page(reportId, owner, code, Map.of("size", "100"));
          checkLimit(format, first.totalElements());
          var rows =
              new SnapshotRows(
                  first,
                  n ->
                      snapshots
                          .page(
                              reportId,
                              owner,
                              code,
                              Map.of("size", "100", "page", String.valueOf(n)))
                          .rows());
          var result =
              new AdmissionsOperationalReport(
                  first.definition(),
                  first.generatedAt(),
                  first.metrics(),
                  first.columns(),
                  rows,
                  first.chart(),
                  first.notes());
          snapshots.saveFile(job.id(), exports.render(result, format, source.filters()));
        });
  }

  public Job detailed(
      String owner, AdmissionsPipelineReportQuery query, AdmissionsDetailedExportFormat format) {
    var job =
        snapshots.create(owner, AdmissionsReportCode.APPLICANT_REGISTERS, "D_" + format.name());
    return schedule(job, () -> snapshots.saveFile(job.id(), details.export(query, format)));
  }

  // Immediate list downloads load a bounded set of applications in one transaction.
  static final int LIST_LIMIT = 5000;

  static void checkLimit(AdmissionsDetailedExportFormat format, long rows) {
    checkLimit(format == AdmissionsDetailedExportFormat.PDF ? LIST_LIMIT : 50000, rows);
  }

  static void checkLimit(int limit, long rows) {
    if (rows > limit)
      throw new ExportCapacityExceeded(
          "This format supports up to "
              + limit
              + " rows per export. Narrow the intake or programme and try again.");
  }

  static class ExportCapacityExceeded extends RuntimeException {
    ExportCapacityExceeded(String message) {
      super(message);
    }
  }

  static final class SnapshotRows extends AbstractList<List<String>> {
    private final java.util.function.IntFunction<List<List<String>>> loader;
    private final int size;
    private int page;
    private List<List<String>> rows;

    SnapshotRows(
        AdmissionsOperationalReport.Results first,
        java.util.function.IntFunction<List<List<String>>> loader) {
      this.loader = loader;
      this.size = Math.toIntExact(first.totalElements());
      this.rows = first.rows();
    }

    public int size() {
      return size;
    }

    public List<String> get(int i) {
      Objects.checkIndex(i, size);
      if (page != i / 100) {
        rows = loader.apply(i / 100);
        page = i / 100;
      }
      return rows.get(i % 100);
    }
  }
}
