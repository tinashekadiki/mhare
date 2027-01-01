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
import zw.ac.uz.emhare.admissions.reporting.infrastructure.persistence.AcceptedStudentsRegister;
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
public class AcceptedStudentsService {
  private final AcceptedStudentsRegister register;
  private final AdmissionsReportSnapshots snapshots;

  public AcceptedStudentsService(
      AcceptedStudentsRegister register, AdmissionsReportSnapshots snapshots) {
    this.register = register;
    this.snapshots = snapshots;
  }

  private static void requireAccess(CoreCurrentUserProfile profile) {
    if (!FacultySelection.central(profile))
      throw new AccessDeniedException("Admissions case access is required.");
  }

  public AcceptedStudentsRegister.Page students(
      CoreCurrentUserProfile profile, Map<String, String> filters, int page, int size) {
    requireAccess(profile);
    var paging = RegisterQuery.page(page, size);
    return register.students(filters, paging.getPageSize(), paging.getOffset());
  }

  public AcceptedStudentsRegister.Options options(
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
  public byte[] pdf(CoreCurrentUserProfile profile, Map<String, String> filters)
      throws IOException {
    requireAccess(profile);
    var results = register.students(filters, 5001, 0);
    AdmissionsReportJobs.checkLimit(AdmissionsDetailedExportFormat.PDF, results.totalElements());
    if (results.content().isEmpty())
      throw new IllegalArgumentException("No accepted students match these filters.");
    var now = Instant.now();
    var first = results.content().getFirst();
    var scope = new ArrayList<ReportHeader.Field>();
    if (filters.containsKey("academicUnitId"))
      scope.add(new ReportHeader.Field("Unit", first.academicUnit()));
    if (filters.containsKey("programmeId"))
      scope.add(new ReportHeader.Field("Programme", first.programmeName()));
    if (filters.containsKey("intakeId"))
      scope.add(new ReportHeader.Field("Intake", first.intakeCode()));
    if (filters.containsKey("search"))
      scope.add(new ReportHeader.Field("Search", filters.get("search")));
    var header =
        ReportHeader.snapshot(
            "Accepted students", ReportHeader.Orientation.LANDSCAPE, now, now, scope);
    var rows =
        results.content().stream()
            .map(
                row ->
                    List.of(
                        row.applicantName() + "\n" + row.applicationNumber(),
                        Objects.toString(row.registrationNumber(), "—"),
                        row.intakeCode() + "\n" + row.applicationTypeName(),
                        row.academicUnit()
                            + "\n"
                            + row.programmeCode()
                            + " · "
                            + row.programmeName(),
                        Objects.toString(row.acceptedAt(), "—"),
                        row.outcome().equals("CONVERTED") ? "Converted" : "Accepted"))
            .toList();
    var columns =
        List.of(
            new Column("Applicant", 160),
            new Column("Registration number", 94),
            new Column("Intake / type", 118),
            new Column("Academic unit / Programme", 215),
            new Column("Accepted on", 90),
            new Column("Status", 80));
    var output = new ReportOutput();
    ReportPdf.write(header, output, body -> body.table(columns, rows, List.of()));
    byte[] pdf = output.toByteArray();
    var job =
        snapshots.create(
            "accepted-students/" + profile.user().id(),
            AdmissionsReportCode.APPLICANT_REGISTERS,
            "PDF");
    snapshots.running(job.id());
    snapshots.saveFile(
        job.id(), new AdmissionsDetailedExport(pdf, "application/pdf", "accepted-students.pdf"));
    return pdf;
  }
}
