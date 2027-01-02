package zw.ac.uz.emhare.admissions.reporting.api.controller;

import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import zw.ac.uz.emhare.admissions.domain.model.ApplicationStatus;
import zw.ac.uz.emhare.admissions.reporting.api.model.AdmissionsPipelineReportResponse;
import zw.ac.uz.emhare.admissions.reporting.application.AdmissionsDetailedExport;
import zw.ac.uz.emhare.admissions.reporting.application.AdmissionsDetailedExportFormat;
import zw.ac.uz.emhare.admissions.reporting.application.AdmissionsOperationalReport;
import zw.ac.uz.emhare.admissions.reporting.application.AdmissionsPipelineReportQuery;
import zw.ac.uz.emhare.admissions.reporting.application.AdmissionsPipelineReportService;
import zw.ac.uz.emhare.admissions.reporting.application.AdmissionsReportCatalogueService;
import zw.ac.uz.emhare.admissions.reporting.application.AdmissionsReportCode;
import zw.ac.uz.emhare.admissions.reporting.application.AdmissionsReportDefinition;
import zw.ac.uz.emhare.admissions.reporting.application.AdmissionsReportJobs;
import zw.ac.uz.emhare.admissions.reporting.infrastructure.persistence.AdmissionsReportSnapshots;
import zw.ac.uz.emhare.admissions.reporting.infrastructure.persistence.AdmissionsReportSnapshots.Job;
import zw.ac.uz.emhare.common.security.permission.DeclaresPermissions;
import zw.ac.uz.emhare.common.security.permission.PermissionGroup;
import zw.ac.uz.emhare.common.security.permission.RequiresPermission;

/** Admissions operational reporting endpoints. @author Tinashe K */
@Validated
@RestController
@PermissionGroup(code = "ADMISSIONS_REPORTS", name = "Admissions reports")
@RequestMapping("/api/admissions/reports")
public class AdmissionsReportController {

  private final AdmissionsPipelineReportService pipelineReportService;
  private final AdmissionsReportCatalogueService reportCatalogueService;
  private final AdmissionsReportSnapshots snapshots;
  private final AdmissionsReportJobs jobs;

  public AdmissionsReportController(
      AdmissionsPipelineReportService pipelineReportService,
      AdmissionsReportCatalogueService reportCatalogueService,
      AdmissionsReportSnapshots snapshots,
      AdmissionsReportJobs jobs) {
    this.pipelineReportService = pipelineReportService;
    this.reportCatalogueService = reportCatalogueService;
    this.snapshots = snapshots;
    this.jobs = jobs;
  }

  @PreAuthorize("@admissionsReportCatalogueService.canReadAny(authentication)")
  @DeclaresPermissions(
      existingOnly = true,
      value = {
        "ADMISSIONS_REPORT_EXPORT",
        "ADMISSIONS_APPLICATION_REVIEW",
        "ADMISSIONS_REPORT_APPLICATION_DEMAND_READ",
        "ADMISSIONS_REPORT_EXECUTIVE_STATISTICS_READ",
        "ADMISSIONS_REPORT_APPLICANT_REGISTERS_READ",
        "ADMISSIONS_REPORT_SPECIAL_CATEGORY_REGISTERS_READ",
        "ADMISSIONS_REPORT_SELECTION_SCHEDULES_READ",
        "ADMISSIONS_REPORT_INTAKE_MOVEMENTS_READ",
        "ADMISSIONS_REPORT_ADMISSIONS_ANALYSIS_READ",
        "ADMISSIONS_REPORT_OFFER_LETTERS_READ",
        "ADMISSIONS_REPORT_PAYMENTS_RECEIVED_READ"
      })
  @GetMapping("/jobs")
  public ResponseEntity<AdmissionsReportSnapshots.TaskPage> history(
      Authentication auth,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "10") int size,
      @RequestParam(defaultValue = "") String search) {
    var permitted = reportCatalogueService.catalogueFor(auth);
    if (permitted.isEmpty()) throw new AccessDeniedException("Report permission required.");
    return ResponseEntity.ok()
        .cacheControl(CacheControl.noStore())
        .body(
            snapshots.history(auth.getName(), permitted, allowedFormats(auth), page, size, search));
  }

  private static Set<String> allowedFormats(Authentication auth) {
    var grants = auth.getAuthorities().stream().map(grant -> grant.getAuthority()).toList();
    if (grants.contains("PERM_ADMISSIONS_APPLICATION_REVIEW"))
      return Set.of("CSV", "PDF", "XLSX", "D_PDF", "D_XLSX", "D_CSV");
    if (grants.contains("PERM_ADMISSIONS_REPORT_EXPORT")) return Set.of("CSV", "PDF", "XLSX");
    return Set.of();
  }

  private Job authorizedJob(Authentication auth, AdmissionsReportCode reportCode, UUID id) {
    var job = snapshots.status(id, auth.getName(), reportCode);
    if (job.format() != null
        && !("RUN".equals(job.format()) && !allowedFormats(auth).isEmpty())
        && !allowedFormats(auth).contains(job.format()))
      throw new AccessDeniedException("Export permission required.");
    return job;
  }

  @PreAuthorize("@admissionsReportCatalogueService.canReadAny(authentication)")
  @DeclaresPermissions({
    "ADMISSIONS_APPLICATION_REVIEW",
    "ADMISSIONS_REPORT_APPLICATION_DEMAND_READ",
    "ADMISSIONS_REPORT_EXECUTIVE_STATISTICS_READ",
    "ADMISSIONS_REPORT_APPLICANT_REGISTERS_READ",
    "ADMISSIONS_REPORT_SPECIAL_CATEGORY_REGISTERS_READ",
    "ADMISSIONS_REPORT_SELECTION_SCHEDULES_READ",
    "ADMISSIONS_REPORT_INTAKE_MOVEMENTS_READ",
    "ADMISSIONS_REPORT_ADMISSIONS_ANALYSIS_READ",
    "ADMISSIONS_REPORT_OFFER_LETTERS_READ",
    "ADMISSIONS_REPORT_PAYMENTS_RECEIVED_READ"
  })
  @GetMapping("/catalogue")
  public List<AdmissionsReportDefinition> catalogue(Authentication authentication) {
    return reportCatalogueService.catalogueFor(authentication);
  }

  @PreAuthorize("@admissionsReportCatalogueService.canRead(authentication, #reportCode)")
  @DeclaresPermissions({
    "ADMISSIONS_APPLICATION_REVIEW",
    "ADMISSIONS_REPORT_APPLICATION_DEMAND_READ",
    "ADMISSIONS_REPORT_EXECUTIVE_STATISTICS_READ",
    "ADMISSIONS_REPORT_APPLICANT_REGISTERS_READ",
    "ADMISSIONS_REPORT_SPECIAL_CATEGORY_REGISTERS_READ",
    "ADMISSIONS_REPORT_SELECTION_SCHEDULES_READ",
    "ADMISSIONS_REPORT_INTAKE_MOVEMENTS_READ",
    "ADMISSIONS_REPORT_ADMISSIONS_ANALYSIS_READ",
    "ADMISSIONS_REPORT_OFFER_LETTERS_READ",
    "ADMISSIONS_REPORT_PAYMENTS_RECEIVED_READ"
  })
  @PostMapping("/{reportCode}/jobs")
  public ResponseEntity<Job> start(
      Authentication auth,
      @PathVariable AdmissionsReportCode reportCode,
      @RequestParam(name = "intakeId", required = false) UUID intakeId,
      @RequestParam(name = "programmeId", required = false) UUID programmeId,
      @RequestParam(name = "applicationTypeId", required = false) UUID applicationTypeId,
      @RequestParam(name = "categoryCode", required = false) @Size(max = 30) String categoryCode,
      @RequestParam(name = "academicUnitId", required = false) UUID academicUnitId,
      @RequestParam(name = "applicationStatus", required = false)
          ApplicationStatus applicationStatus,
      @RequestParam(name = "genderCode", required = false) @Size(max = 30) String genderCode,
      @RequestParam(name = "paidFrom", required = false) java.time.LocalDate paidFrom,
      @RequestParam(name = "paidTo", required = false) java.time.LocalDate paidTo) {
    boolean payments = reportCode == AdmissionsReportCode.PAYMENTS_RECEIVED;
    if (reportCode != AdmissionsReportCode.APPLICANT_REGISTERS && applicationStatus != null)
      throw new IllegalArgumentException("The status filter requires the applicant register.");
    if (reportCode != AdmissionsReportCode.APPLICANT_REGISTERS
        && !payments
        && academicUnitId != null)
      throw new IllegalArgumentException(
          "The unit filter requires the applicant register or payments received report.");
    if (!payments && (paidFrom != null || paidTo != null))
      throw new IllegalArgumentException("Paid dates require the payments received report.");
    return ResponseEntity.accepted()
        .cacheControl(CacheControl.noStore())
        .body(
            jobs.prepare(
                auth.getName(),
                reportCode,
                AdmissionsPipelineReportQuery.of(
                        intakeId, programmeId, applicationTypeId, categoryCode, genderCode)
                    .forRegister(pipelineReportService.unitScope(academicUnitId), applicationStatus)
                    .paidBetween(paidFrom, paidTo)));
  }

  @PreAuthorize("@admissionsReportCatalogueService.canRead(authentication, #reportCode)")
  @DeclaresPermissions({
    "ADMISSIONS_REPORT_EXPORT",
    "ADMISSIONS_APPLICATION_REVIEW",
    "ADMISSIONS_REPORT_APPLICATION_DEMAND_READ",
    "ADMISSIONS_REPORT_EXECUTIVE_STATISTICS_READ",
    "ADMISSIONS_REPORT_APPLICANT_REGISTERS_READ",
    "ADMISSIONS_REPORT_SPECIAL_CATEGORY_REGISTERS_READ",
    "ADMISSIONS_REPORT_SELECTION_SCHEDULES_READ",
    "ADMISSIONS_REPORT_INTAKE_MOVEMENTS_READ",
    "ADMISSIONS_REPORT_ADMISSIONS_ANALYSIS_READ",
    "ADMISSIONS_REPORT_OFFER_LETTERS_READ",
    "ADMISSIONS_REPORT_PAYMENTS_RECEIVED_READ"
  })
  @GetMapping("/{reportCode}/jobs/{id}")
  public ResponseEntity<Job> status(
      Authentication auth, @PathVariable AdmissionsReportCode reportCode, @PathVariable UUID id) {
    return ResponseEntity.ok()
        .cacheControl(CacheControl.noStore())
        .body(authorizedJob(auth, reportCode, id));
  }

  @PreAuthorize("@admissionsReportCatalogueService.canRead(authentication, #reportCode)")
  @DeclaresPermissions({
    "ADMISSIONS_APPLICATION_REVIEW",
    "ADMISSIONS_REPORT_APPLICATION_DEMAND_READ",
    "ADMISSIONS_REPORT_EXECUTIVE_STATISTICS_READ",
    "ADMISSIONS_REPORT_APPLICANT_REGISTERS_READ",
    "ADMISSIONS_REPORT_SPECIAL_CATEGORY_REGISTERS_READ",
    "ADMISSIONS_REPORT_SELECTION_SCHEDULES_READ",
    "ADMISSIONS_REPORT_INTAKE_MOVEMENTS_READ",
    "ADMISSIONS_REPORT_ADMISSIONS_ANALYSIS_READ",
    "ADMISSIONS_REPORT_OFFER_LETTERS_READ",
    "ADMISSIONS_REPORT_PAYMENTS_RECEIVED_READ"
  })
  @GetMapping("/{reportCode}/jobs/{id}/page")
  public ResponseEntity<AdmissionsOperationalReport.Results> page(
      Authentication auth,
      @PathVariable AdmissionsReportCode reportCode,
      @PathVariable UUID id,
      @RequestParam java.util.Map<String, String> params) {
    return ResponseEntity.ok()
        .cacheControl(CacheControl.noStore())
        .body(snapshots.page(id, auth.getName(), reportCode, params));
  }

  @PreAuthorize(
      "hasAuthority('PERM_ADMISSIONS_APPLICATION_REVIEW') or"
          + " (hasAuthority('PERM_ADMISSIONS_REPORT_EXPORT') and"
          + " @admissionsReportCatalogueService.canRead(authentication, #reportCode))")
  @DeclaresPermissions({
    "ADMISSIONS_APPLICATION_REVIEW",
    "ADMISSIONS_REPORT_APPLICATION_DEMAND_READ",
    "ADMISSIONS_REPORT_EXECUTIVE_STATISTICS_READ",
    "ADMISSIONS_REPORT_APPLICANT_REGISTERS_READ",
    "ADMISSIONS_REPORT_SPECIAL_CATEGORY_REGISTERS_READ",
    "ADMISSIONS_REPORT_SELECTION_SCHEDULES_READ",
    "ADMISSIONS_REPORT_INTAKE_MOVEMENTS_READ",
    "ADMISSIONS_REPORT_ADMISSIONS_ANALYSIS_READ",
    "ADMISSIONS_REPORT_OFFER_LETTERS_READ",
    "ADMISSIONS_REPORT_PAYMENTS_RECEIVED_READ",
    "ADMISSIONS_REPORT_EXPORT"
  })
  @PostMapping("/{reportCode}/jobs/{id}/exports")
  public ResponseEntity<Job> export(
      Authentication auth,
      @PathVariable AdmissionsReportCode reportCode,
      @PathVariable UUID id,
      @RequestParam @Size(max = 10) String format) {
    return ResponseEntity.accepted()
        .cacheControl(CacheControl.noStore())
        .body(
            jobs.export(
                auth.getName(), reportCode, id, AdmissionsDetailedExportFormat.from(format)));
  }

  @PreAuthorize(
      "hasAuthority('PERM_ADMISSIONS_APPLICATION_REVIEW') or"
          + " (hasAuthority('PERM_ADMISSIONS_REPORT_EXPORT') and"
          + " @admissionsReportCatalogueService.canRead(authentication, #reportCode))")
  @DeclaresPermissions({
    "ADMISSIONS_APPLICATION_REVIEW",
    "ADMISSIONS_REPORT_APPLICATION_DEMAND_READ",
    "ADMISSIONS_REPORT_EXECUTIVE_STATISTICS_READ",
    "ADMISSIONS_REPORT_APPLICANT_REGISTERS_READ",
    "ADMISSIONS_REPORT_SPECIAL_CATEGORY_REGISTERS_READ",
    "ADMISSIONS_REPORT_SELECTION_SCHEDULES_READ",
    "ADMISSIONS_REPORT_INTAKE_MOVEMENTS_READ",
    "ADMISSIONS_REPORT_ADMISSIONS_ANALYSIS_READ",
    "ADMISSIONS_REPORT_OFFER_LETTERS_READ",
    "ADMISSIONS_REPORT_PAYMENTS_RECEIVED_READ",
    "ADMISSIONS_REPORT_EXPORT"
  })
  @GetMapping("/{reportCode}/jobs/{id}/file")
  public ResponseEntity<byte[]> download(
      Authentication auth, @PathVariable AdmissionsReportCode reportCode, @PathVariable UUID id) {
    authorizedJob(auth, reportCode, id);
    AdmissionsDetailedExport export = snapshots.file(id, auth.getName(), reportCode);
    return ResponseEntity.ok()
        .contentType(MediaType.parseMediaType(export.contentType()))
        .header(
            HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + export.fileName() + "\"")
        .cacheControl(CacheControl.noStore())
        .body(export.content());
  }

  @PreAuthorize("@admissionsReportCatalogueService.canReadAny(authentication)")
  @DeclaresPermissions({
    "ADMISSIONS_APPLICATION_REVIEW",
    "ADMISSIONS_REPORT_APPLICATION_DEMAND_READ",
    "ADMISSIONS_REPORT_EXECUTIVE_STATISTICS_READ",
    "ADMISSIONS_REPORT_APPLICANT_REGISTERS_READ",
    "ADMISSIONS_REPORT_SPECIAL_CATEGORY_REGISTERS_READ",
    "ADMISSIONS_REPORT_SELECTION_SCHEDULES_READ",
    "ADMISSIONS_REPORT_INTAKE_MOVEMENTS_READ",
    "ADMISSIONS_REPORT_ADMISSIONS_ANALYSIS_READ",
    "ADMISSIONS_REPORT_OFFER_LETTERS_READ",
    "ADMISSIONS_REPORT_PAYMENTS_RECEIVED_READ"
  })
  @GetMapping("/lookups/{resource}")
  public zw.ac.uz.emhare.admissions.reporting.infrastructure.persistence
          .AdmissionsPipelineReportRepository.Options
      lookup(@PathVariable String resource, @RequestParam java.util.Map<String, String> params) {
    return pipelineReportService.options(resource, params);
  }

  @RequiresPermission(
      value = "ADMISSIONS_APPLICATION_REVIEW",
      name = "Review applications",
      scopes = {"INSTITUTION", "ACADEMIC_UNIT"})
  @GetMapping("/pipeline-summary")
  public AdmissionsPipelineReportResponse pipelineSummary(
      @RequestParam(name = "intakeId", required = false) UUID intakeId,
      @RequestParam(name = "programmeId", required = false) UUID programmeId,
      @RequestParam(name = "applicationTypeId", required = false) UUID applicationTypeId,
      @RequestParam(name = "categoryCode", required = false) @Size(max = 30) String categoryCode,
      @RequestParam(name = "genderCode", required = false) @Size(max = 30) String genderCode) {
    return AdmissionsPipelineReportResponse.from(
        pipelineReportService.dashboard(
            AdmissionsPipelineReportQuery.of(
                intakeId, programmeId, applicationTypeId, categoryCode, genderCode)));
  }

  @RequiresPermission(
      value = "ADMISSIONS_APPLICATION_REVIEW",
      name = "Review applications",
      scopes = {"INSTITUTION", "ACADEMIC_UNIT"})
  @PostMapping("/detailed-export/jobs")
  public ResponseEntity<Job> detailedExport(
      Authentication auth,
      @RequestParam(name = "intakeId", required = false) UUID intakeId,
      @RequestParam(name = "programmeId", required = false) UUID programmeId,
      @RequestParam(name = "applicationTypeId", required = false) UUID applicationTypeId,
      @RequestParam(name = "categoryCode", required = false) @Size(max = 30) String categoryCode,
      @RequestParam(name = "genderCode", required = false) @Size(max = 30) String genderCode,
      @RequestParam(name = "academicUnitId", required = false) UUID academicUnitId,
      @RequestParam(name = "applicationStatus", required = false)
          ApplicationStatus applicationStatus,
      @RequestParam @Size(max = 10) String format) {
    return ResponseEntity.accepted()
        .cacheControl(CacheControl.noStore())
        .body(
            jobs.detailed(
                auth.getName(),
                AdmissionsPipelineReportQuery.of(
                        intakeId, programmeId, applicationTypeId, categoryCode, genderCode)
                    .forRegister(
                        pipelineReportService.unitScope(academicUnitId), applicationStatus),
                AdmissionsDetailedExportFormat.from(format)));
  }
}
