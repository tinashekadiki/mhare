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

  @RequiresPermission(value = "STUDENT_RECORDS_REPORT_READ", name = "Student records report read")
  @GetMapping
  public List<AdmissionsRegistrationOutcome> outcomes() {
    return service.outcomes();
  }
}
