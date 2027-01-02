package zw.ac.uz.emhare.studentrecords.reporting.registration.api.controller;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import zw.ac.uz.emhare.common.security.EmhareCurrentUserResolver;
import zw.ac.uz.emhare.common.security.RegistrationNumberLookup;
import zw.ac.uz.emhare.common.security.permission.PermissionGroup;
import zw.ac.uz.emhare.common.security.permission.RequiresPermission;
import zw.ac.uz.emhare.studentrecords.reporting.registration.RegistrationReportingService;
import zw.ac.uz.emhare.studentrecords.reporting.registration.RegistrationReportingService.ReportRequestSummary;
import zw.ac.uz.emhare.studentrecords.reporting.registration.domain.model.RegistrationReportRequest.OutputFormat;
import zw.ac.uz.emhare.studentrecords.reporting.registration.domain.model.RegistrationReportType;
import zw.ac.uz.emhare.studentrecords.reporting.registration.infrastructure.persistence.RegistrationOperationalReportRepository.ReportPage;
import zw.ac.uz.emhare.studentrecords.reporting.registration.infrastructure.persistence.RegistrationOperationalReportRepository.ReportScope;

/** Paginated operational registers and governed exports. @author Tinashe K */
@RestController
@PermissionGroup(code = "STUDENT_RECORDS_REPORTS", name = "Student records reports")
@RequestMapping("/api/student-records/registration-reports")
public class RegistrationReportingController {
  private final RegistrationReportingService service;
  private final EmhareCurrentUserResolver currentUsers;

  public RegistrationReportingController(
      RegistrationReportingService service, EmhareCurrentUserResolver currentUsers) {
    this.service = service;
    this.currentUsers = currentUsers;
  }

  @RequiresPermission(value = "STUDENT_RECORDS_REPORT_READ", name = "Student records report read")
  @GetMapping("/register")
  @RegistrationNumberLookup
  public ReportPage report(
      @RequestParam RegistrationReportType reportType,
      @RequestParam(required = false) UUID academicPeriodId,
      @RequestParam(required = false) UUID programmeId,
      @RequestParam(required = false) UUID academicUnitId,
      @RequestParam(required = false) UUID moduleId,
      @RequestParam(defaultValue = "0") @Min(0) int page,
      @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size,
      @RequestParam Map<String, String> parameters) {
    return service.report(
        reportType,
        new ReportScope(academicPeriodId, programmeId, academicUnitId, moduleId),
        page,
        size,
        parameters);
  }

  @RequiresPermission(value = "STUDENT_RECORDS_REPORT_READ", name = "Student records report read")
  @GetMapping("/requests")
  public Page<ReportRequestSummary> requests(
      Authentication authentication,
      @RequestParam(defaultValue = "0") @Min(0) int page,
      @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size,
      @RequestParam java.util.Map<String, String> params) {
    return service.requests(actor(authentication), page, size, params);
  }

  @RequiresPermission(value = "STUDENT_RECORDS_REPORT_READ", name = "Student records report read")
  @GetMapping("/jobs/{id}")
  public ReportRequestSummary job(Authentication authentication, @PathVariable UUID id) {
    return service.job(actor(authentication), id);
  }

  @RequiresPermission(value = "STUDENT_RECORDS_REPORT_READ", name = "Student records report read")
  @GetMapping("/jobs")
  public RegistrationReportingService.JobPage jobs(
      Authentication authentication,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "25") int size,
      @RequestParam(defaultValue = "") String search) {
    return service.jobs(actor(authentication), page, size, search);
  }

  @RequiresPermission(value = "STUDENT_RECORDS_REPORT_READ", name = "Student records report read")
  @PostMapping("/requests")
  public ReportRequestSummary requestExport(
      Authentication authentication, @Valid @RequestBody ExportRequest body) {
    return service.requestExport(
        body.reportType(),
        body.outputFormat(),
        new ReportScope(
            body.academicPeriodId(), body.programmeId(), body.academicUnitId(), body.moduleId()),
        actor(authentication));
  }

  private UUID actor(Authentication authentication) {
    return currentUsers
        .fromAuthentication(authentication)
        .orElseThrow(() -> new IllegalStateException("Authenticated user is required."))
        .auditUserId();
  }

  public record ExportRequest(
      @NotNull RegistrationReportType reportType,
      @NotNull OutputFormat outputFormat,
      UUID academicPeriodId,
      UUID programmeId,
      UUID academicUnitId,
      UUID moduleId) {}
}
