package zw.ac.uz.emhare.admissions.reporting.application;

import java.io.IOException;
import java.time.Instant;
import java.util.*;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import zw.ac.uz.emhare.admissions.application.FacultySelection;
import zw.ac.uz.emhare.admissions.integration.CoreIdentityClient.CoreCurrentUserProfile;
import zw.ac.uz.emhare.admissions.reporting.infrastructure.persistence.AdmissionsOutcomesRegister;
import zw.ac.uz.emhare.admissions.reporting.infrastructure.persistence.AdmissionsReportSnapshots;
import zw.ac.uz.emhare.common.persistence.RegisterQuery;
import zw.ac.uz.emhare.common.report.ReportHeader;
import zw.ac.uz.emhare.common.report.ReportPdf;
import zw.ac.uz.emhare.common.report.ReportPdf.Column;

/**
 * Completion ends the faculty assignment, so only central case access applies. @author Tinashe K
 */
@Service
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class AdmissionsOutcomesService {
  private final AdmissionsOutcomesRegister register;
  private final AdmissionsReportSnapshots snapshots;

  public AdmissionsOutcomesService(
      AdmissionsOutcomesRegister register, AdmissionsReportSnapshots snapshots) {
    this.register = register;
    this.snapshots = snapshots;
  }

  private static void requireAccess(CoreCurrentUserProfile profile) {
    if (!FacultySelection.central(profile))
      throw new AccessDeniedException("Admissions case access is required.");
  }

  public AdmissionsOutcomesRegister.Page outcomes(
      CoreCurrentUserProfile profile, Map<String, String> filters, int page, int size) {
    requireAccess(profile);
    var paging = RegisterQuery.page(page, size);
    return register.outcomes(filters, paging.getPageSize(), paging.getOffset());
  }

  public AdmissionsOutcomesRegister.Options options(
      CoreCurrentUserProfile profile,
      boolean programmes,
      UUID parent,
      String search,
      List<UUID> ids,
      int page,
      int size) {
    requireAccess(profile);
    return register.options(programmes, parent, search, ids, page, size);
  }

  @Transactional(isolation = Isolation.REPEATABLE_READ)
  public AdmissionsDetailedExport export(
      CoreCurrentUserProfile profile,
      Map<String, String> filters,
      AdmissionsDetailedExportFormat format)
      throws IOException {
    var file = prepare(profile, filters).write(format);
    var job =
        snapshots.create(
            "outcomes/" + profile.user().id(),
            AdmissionsReportCode.APPLICANT_REGISTERS,
            format.name());
    snapshots.running(job.id());
    snapshots.saveFile(job.id(), file);
    return file;
  }

  AdmissionsRunRenderer.Writer prepare(CoreCurrentUserProfile profile, Map<String, String> filters)
      throws IOException {
    requireAccess(profile);
    var results = register.outcomes(filters, AdmissionsReportJobs.LIST_LIMIT + 1, 0);
    AdmissionsReportJobs.checkLimit(AdmissionsReportJobs.LIST_LIMIT, results.totalElements());
    if (results.content().isEmpty())
      throw new IllegalArgumentException("No outcomes match these filters.");
    var header = header(filters, results);
    return format -> {
      try {
        return format == AdmissionsDetailedExportFormat.PDF
            ? pdf(header, results)
            : new AdmissionsSpreadsheet<>(
                    "Outcomes",
                    List.of(
                        "Applicant",
                        "Application number",
                        "Registration number",
                        "Intake",
                        "Application type",
                        "Academic unit",
                        "Programme code",
                        "Programme name",
                        "Outcome date",
                        "Outcome",
                        "Status"),
                    results.content(),
                    row ->
                        List.of(
                            row.applicantName(),
                            row.applicationNumber(),
                            Objects.toString(row.registrationNumber(), ""),
                            row.intakeCode(),
                            row.applicationTypeName(),
                            row.academicUnit(),
                            row.programmeCode(),
                            row.programmeName(),
                            Objects.toString(row.outcomeDate(), ""),
                            outcomeGroup(row.outcome()),
                            label(row.outcome())))
                .generate("outcomes-report", format, header);
      } catch (IOException failure) {
        throw new java.io.UncheckedIOException(failure);
      }
    };
  }

  private static String outcomeGroup(String status) {
    return status.equals("REJECTED") ? "Rejected" : "Accepted";
  }

  private static String outcomeAndStatus(String status) {
    var group = outcomeGroup(status);
    var detail = label(status);
    return group.equals(detail) ? group : group + "\n" + detail;
  }

  private static String label(String status) {
    return status.charAt(0) + status.substring(1).toLowerCase(Locale.ROOT);
  }

  private static ReportHeader header(
      Map<String, String> filters, AdmissionsOutcomesRegister.Page results) throws IOException {
    var now = Instant.now();
    var first = results.content().getFirst();
    var scope = new ArrayList<ReportHeader.Field>();
    if (filters.containsKey("academicUnitId"))
      scope.add(new ReportHeader.Field("Unit tree", first.academicUnit()));
    if (filters.containsKey("programmeId"))
      scope.add(
          new ReportHeader.Field(
              "Programme", first.programmeCode() + " · " + first.programmeName()));
    if (filters.containsKey("intakeId"))
      scope.add(new ReportHeader.Field("Intake", first.intakeCode()));
    if (filters.containsKey("search"))
      scope.add(new ReportHeader.Field("Search", filters.get("search")));
    if (filters.containsKey("outcome"))
      scope.add(new ReportHeader.Field("Outcome", label(filters.get("outcome"))));
    return ReportHeader.snapshot(
        "Outcomes report", ReportHeader.Orientation.LANDSCAPE, now, now, scope);
  }

  private static AdmissionsDetailedExport pdf(
      ReportHeader header, AdmissionsOutcomesRegister.Page results) throws IOException {
    var rows =
        results.content().stream()
            .map(
                row ->
                    List.of(
                        row.applicantName() + "\n" + row.applicationNumber(),
                        Objects.toString(row.registrationNumber(), "—"),
                        row.intakeCode() + "\n" + row.applicationTypeName(),
                        row.academicUnit() + "\n" + row.programmes(),
                        Objects.toString(row.outcomeDate(), "—"),
                        outcomeAndStatus(row.outcome())))
            .toList();
    var columns =
        List.of(
            new Column("Applicant", 160),
            new Column("Registration number", 94),
            new Column("Intake / type", 118),
            new Column("Academic unit / Programme", 215),
            new Column("Outcome date", 90),
            new Column("Outcome / status", 80));
    var output = new ReportOutput();
    ReportPdf.write(header, output, body -> body.table(columns, rows, List.of()));
    return new AdmissionsDetailedExport(
        output.toByteArray(), "application/pdf", "outcomes-report.pdf");
  }
}
