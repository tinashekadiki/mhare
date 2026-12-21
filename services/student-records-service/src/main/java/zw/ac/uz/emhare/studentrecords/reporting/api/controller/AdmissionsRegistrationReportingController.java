package zw.ac.uz.emhare.studentrecords.reporting.api.controller;

import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import zw.ac.uz.emhare.common.security.permission.PermissionGroup;
import zw.ac.uz.emhare.common.security.permission.RequiresPermission;
import zw.ac.uz.emhare.studentrecords.reporting.AdmissionsRegistrationOutcome;
import zw.ac.uz.emhare.studentrecords.reporting.AdmissionsRegistrationReportingService;

/** Authoritative registration outcomes consumed by Admissions reporting. @author Tinashe K */
@RestController
@PermissionGroup(code = "STUDENT_RECORDS_REPORTS", name = "Student records reports")
@RequestMapping("/api/student-records/reporting/admissions-registration-outcomes")
public class AdmissionsRegistrationReportingController {

  private final AdmissionsRegistrationReportingService service;

  public AdmissionsRegistrationReportingController(AdmissionsRegistrationReportingService service) {
    this.service = service;
  }

  @zw.ac.uz.emhare.common.security.permission.PublicEndpoint(
      "Only the Admissions service can check Registry ownership for a scoped case.")
  @org.springframework.security.access.prepost.PreAuthorize(
      "isAuthenticated() and principal.claims['azp'] =="
          + " @environment.getProperty('emhare.student-records.admissions-service-client-id') and"
          + " principal.claims['preferred_username'] == 'service-account-' +"
          + " principal.claims['azp']")
  @GetMapping("/{applicationId}/registry-ownership")
  public boolean governsApplication(
      @org.springframework.web.bind.annotation.PathVariable java.util.UUID applicationId) {
    return service.governsApplication(applicationId);
  }

  @RequiresPermission(
      value = "STUDENT_RECORDS_ADMISSION_CORRECTION_CONFIRM",
      name = "Confirm Registry evidence for an admissions correction",
      risk = zw.ac.uz.emhare.common.security.permission.PermissionRisk.CRITICAL)
  @org.springframework.web.bind.annotation.PostMapping("/verify-correction")
  public zw.ac.uz.emhare.common.admissions.AdmissionCorrectionEvidence.Verification
      verifyCorrection(
          @org.springframework.web.bind.annotation.RequestBody
              zw.ac.uz.emhare.common.admissions.AdmissionCorrectionEvidence evidence) {
    return service.verifyCorrection(evidence);
  }

  @RequiresPermission(value = "STUDENT_RECORDS_REPORT_READ", name = "Student records report read")
  @org.springframework.web.bind.annotation.PostMapping("/by-application")
  public List<AdmissionsRegistrationOutcome> outcomes(
      @org.springframework.web.bind.annotation.RequestBody List<java.util.UUID> ids) {
    return service.outcomes(ids);
  }
}
