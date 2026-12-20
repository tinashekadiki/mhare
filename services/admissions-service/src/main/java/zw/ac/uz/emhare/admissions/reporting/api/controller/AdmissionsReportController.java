package zw.ac.uz.emhare.admissions.reporting.api.controller;

import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import zw.ac.uz.emhare.admissions.reporting.api.model.AdmissionsPipelineReportResponse;
import zw.ac.uz.emhare.admissions.reporting.application.AdmissionsDetailedExport;
import zw.ac.uz.emhare.admissions.reporting.application.AdmissionsDetailedExportFormat;
import zw.ac.uz.emhare.admissions.reporting.application.AdmissionsDetailedExportService;
import zw.ac.uz.emhare.admissions.reporting.application.AdmissionsOperationalReport;
import zw.ac.uz.emhare.admissions.reporting.application.AdmissionsOperationalReportExportService;
import zw.ac.uz.emhare.admissions.reporting.application.AdmissionsOperationalReportService;
import zw.ac.uz.emhare.admissions.reporting.application.AdmissionsPipelineReportQuery;
import zw.ac.uz.emhare.admissions.reporting.application.AdmissionsPipelineReportService;
import zw.ac.uz.emhare.admissions.reporting.application.AdmissionsReportCatalogueService;
import zw.ac.uz.emhare.admissions.reporting.application.AdmissionsReportCode;
import zw.ac.uz.emhare.admissions.reporting.application.AdmissionsReportDefinition;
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
  private final AdmissionsDetailedExportService detailedExportService;
  private final AdmissionsReportCatalogueService reportCatalogueService;
  private final AdmissionsOperationalReportService operationalReportService;
  private final AdmissionsOperationalReportExportService operationalReportExportService;

  public AdmissionsReportController(
      AdmissionsPipelineReportService pipelineReportService,
      AdmissionsDetailedExportService detailedExportService,
      AdmissionsReportCatalogueService reportCatalogueService,
      AdmissionsOperationalReportService operationalReportService,
      AdmissionsOperationalReportExportService operationalReportExportService) {
    this.pipelineReportService = pipelineReportService;
    this.detailedExportService = detailedExportService;
    this.reportCatalogueService = reportCatalogueService;
    this.operationalReportService = operationalReportService;
    this.operationalReportExportService = operationalReportExportService;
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
    "ADMISSIONS_REPORT_OFFER_LETTERS_READ"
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
    "ADMISSIONS_REPORT_OFFER_LETTERS_READ"
  })
  @GetMapping("/{reportCode}")
  public AdmissionsOperationalReport operationalReport(
      @PathVariable AdmissionsReportCode reportCode,
      @RequestParam(name = "intakeId", required = false) UUID intakeId,
      @RequestParam(name = "programmeId", required = false) UUID programmeId,
      @RequestParam(name = "applicationTypeId", required = false) UUID applicationTypeId,
      @RequestParam(name = "categoryCode", required = false) @Size(max = 30) String categoryCode,
      @RequestParam(name = "genderCode", required = false) @Size(max = 30) String genderCode) {
    return operationalReportService.generate(
        reportCode,
        AdmissionsPipelineReportQuery.of(
            intakeId, programmeId, applicationTypeId, categoryCode, genderCode));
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
    "ADMISSIONS_REPORT_OFFER_LETTERS_READ"
  })
  @GetMapping("/{reportCode}/page")
  public AdmissionsOperationalReport.Results reportPage(
      @RequestParam java.util.Map<String, String> params,
      @PathVariable AdmissionsReportCode reportCode,
      @RequestParam(name = "intakeId", required = false) UUID intakeId,
      @RequestParam(name = "programmeId", required = false) UUID programmeId,
      @RequestParam(name = "applicationTypeId", required = false) UUID applicationTypeId,
      @RequestParam(name = "categoryCode", required = false) @Size(max = 30) String categoryCode,
      @RequestParam(name = "genderCode", required = false) @Size(max = 30) String genderCode) {
    return operationalReportService
        .generate(
            reportCode,
            AdmissionsPipelineReportQuery.of(
                intakeId, programmeId, applicationTypeId, categoryCode, genderCode))
        .page(params);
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
    "ADMISSIONS_REPORT_EXPORT"
  })
  @GetMapping("/{reportCode}/export")
  public ResponseEntity<byte[]> operationalExport(
      @PathVariable AdmissionsReportCode reportCode,
      @RequestParam(name = "intakeId", required = false) UUID intakeId,
      @RequestParam(name = "programmeId", required = false) UUID programmeId,
      @RequestParam(name = "applicationTypeId", required = false) UUID applicationTypeId,
      @RequestParam(name = "categoryCode", required = false) @Size(max = 30) String categoryCode,
      @RequestParam(name = "genderCode", required = false) @Size(max = 30) String genderCode,
      @RequestParam(name = "format") @Size(max = 10) String format) {
    AdmissionsDetailedExport export =
        operationalReportExportService.export(
            reportCode,
            AdmissionsPipelineReportQuery.of(
                intakeId, programmeId, applicationTypeId, categoryCode, genderCode),
            AdmissionsDetailedExportFormat.from(format));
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
    "ADMISSIONS_REPORT_OFFER_LETTERS_READ"
  })
  @GetMapping("/lookups/{resource}")
  public zw.ac.uz.emhare.admissions.reporting.infrastructure.persistence
          .AdmissionsPipelineReportRepository.Options
      lookup(@PathVariable String resource, @RequestParam java.util.Map<String, String> params) {
    return pipelineReportService.options(resource, params);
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
    "ADMISSIONS_REPORT_OFFER_LETTERS_READ"
  })
  @GetMapping("/filter-options")
  public AdmissionsPipelineReportResponse.FilterOptionsResponse filterOptions() {
    return AdmissionsPipelineReportResponse.FilterOptionsResponse.from(
        pipelineReportService.filterOptions());
  }

  @RequiresPermission(value = "ADMISSIONS_APPLICATION_REVIEW", name = "Review applications")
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

  @RequiresPermission(value = "ADMISSIONS_APPLICATION_REVIEW", name = "Review applications")
  @GetMapping("/detailed-export")
  public ResponseEntity<byte[]> detailedExport(
      @RequestParam(name = "intakeId", required = false) UUID intakeId,
      @RequestParam(name = "programmeId", required = false) UUID programmeId,
      @RequestParam(name = "applicationTypeId", required = false) UUID applicationTypeId,
      @RequestParam(name = "categoryCode", required = false) @Size(max = 30) String categoryCode,
      @RequestParam(name = "genderCode", required = false) @Size(max = 30) String genderCode,
      @RequestParam(name = "format") @Size(max = 10) String format) {
    AdmissionsDetailedExport export =
        detailedExportService.export(
            AdmissionsPipelineReportQuery.of(
                intakeId, programmeId, applicationTypeId, categoryCode, genderCode),
            AdmissionsDetailedExportFormat.from(format));
    return ResponseEntity.ok()
        .contentType(MediaType.parseMediaType(export.contentType()))
        .header(
            HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + export.fileName() + "\"")
        .cacheControl(CacheControl.noStore())
        .body(export.content());
  }
}
