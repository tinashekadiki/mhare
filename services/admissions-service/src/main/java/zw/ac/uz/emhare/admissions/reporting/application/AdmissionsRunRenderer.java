package zw.ac.uz.emhare.admissions.reporting.application;

import java.util.*;
import java.util.function.IntConsumer;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import zw.ac.uz.emhare.admissions.domain.model.ApplicationStatus;
import zw.ac.uz.emhare.admissions.integration.CoreIdentityClient;
import zw.ac.uz.emhare.admissions.reporting.infrastructure.persistence.AdmissionsReportSnapshots;
import zw.ac.uz.emhare.common.report.ReportRuns;

/**
 * Keep all formats on the same database snapshot, even during concurrent selection. @author Tinashe
 * K
 */
@Service
public class AdmissionsRunRenderer {
  private final AdmissionsReportSnapshots snapshots;
  private final AdmissionsOperationalReportService reports;
  private final AdmissionsOperationalReportExportService exports;
  private final AdmissionsDetailedExportService registers;
  private final ReportAcademicUnits units;
  private final FacultySelectionSheet selection;
  private final AdmissionsOutcomesService outcomes;
  private final CoreIdentityClient identity;

  public AdmissionsRunRenderer(
      AdmissionsReportSnapshots snapshots,
      AdmissionsOperationalReportService reports,
      AdmissionsOperationalReportExportService exports,
      AdmissionsDetailedExportService registers,
      ReportAcademicUnits units,
      FacultySelectionSheet selection,
      AdmissionsOutcomesService outcomes,
      CoreIdentityClient identity) {
    this.snapshots = snapshots;
    this.reports = reports;
    this.exports = exports;
    this.registers = registers;
    this.units = units;
    this.selection = selection;
    this.outcomes = outcomes;
    this.identity = identity;
  }

  private static UUID id(Map<String, String> parameters, String key) {
    return parameters.containsKey(key) ? UUID.fromString(parameters.get(key)) : null;
  }

  interface Writer {
    AdmissionsDetailedExport write(AdmissionsDetailedExportFormat format) throws Exception;
  }

  @Transactional(
      isolation = Isolation.REPEATABLE_READ,
      timeout = 480,
      rollbackFor = Exception.class)
  public ReportRuns.Files render(
      UUID runId,
      Authentication actor,
      String code,
      Map<String, String> parameters,
      IntConsumer progress)
      throws Exception {
    Writer writer;
    if (code.equals("selection") || code.equals("outcomes")) {
      var profile = identity.syncCurrentUser(actor);
      writer =
          code.equals("selection")
              ? format -> selection.export(profile, parameters, format)
              : format -> outcomes.export(profile, parameters, format);
    } else {
      var register = code.equals("detailed") || code.equals("APPLICANT_REGISTERS");
      if (!register
          && (parameters.containsKey("academicUnitId")
              || parameters.containsKey("applicationStatus")))
        throw new IllegalArgumentException("Invalid filters");
      var query =
          AdmissionsPipelineReportQuery.of(
                  id(parameters, "intakeId"),
                  id(parameters, "programmeId"),
                  id(parameters, "applicationTypeId"),
                  parameters.get("categoryCode"),
                  parameters.get("genderCode"))
              .forRegister(
                  units.scope(id(parameters, "academicUnitId")),
                  parameters.containsKey("applicationStatus")
                      ? ApplicationStatus.valueOf(parameters.get("applicationStatus"))
                      : null);
      if (code.equals("detailed")) writer = format -> registers.export(query, format);
      else {
        var family = AdmissionsReportCode.valueOf(code);
        var owner = actor.getName();
        snapshots.create(runId, owner, family, "RUN", query);
        snapshots.running(runId);
        reports.prepare(family, query, snapshots, runId);
        var first = snapshots.page(runId, owner, family, Map.of("size", "100"));
        AdmissionsReportJobs.checkLimit(AdmissionsDetailedExportFormat.PDF, first.totalElements());
        var rows =
            new AdmissionsReportJobs.SnapshotRows(
                first,
                n ->
                    snapshots
                        .page(
                            runId, owner, family, Map.of("size", "100", "page", String.valueOf(n)))
                        .rows());
        var report =
            new AdmissionsOperationalReport(
                first.definition(),
                first.generatedAt(),
                first.metrics(),
                first.columns(),
                rows,
                first.chart(),
                first.notes());
        writer = format -> exports.render(report, format, query);
      }
    }
    var pdf = writer.write(AdmissionsDetailedExportFormat.PDF);
    progress.accept(2);
    var csv = writer.write(AdmissionsDetailedExportFormat.CSV);
    progress.accept(3);
    var excel = writer.write(AdmissionsDetailedExportFormat.XLSX);
    return new ReportRuns.Files(
        pdf.fileName().replaceFirst("[.]pdf$", ""), pdf.content(), csv.content(), excel.content());
  }
}
