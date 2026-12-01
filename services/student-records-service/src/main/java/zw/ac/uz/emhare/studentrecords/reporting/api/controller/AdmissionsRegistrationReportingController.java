package zw.ac.uz.emhare.studentrecords.reporting.api.controller;

import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import zw.ac.uz.emhare.studentrecords.reporting.AdmissionsRegistrationOutcome;
import zw.ac.uz.emhare.studentrecords.reporting.AdmissionsRegistrationReportingService;

/** Authoritative registration outcomes consumed by Admissions reporting. @author Tinashe K */
@RestController
@RequestMapping("/api/student-records/reporting/admissions-registration-outcomes")
public class AdmissionsRegistrationReportingController {

  private final AdmissionsRegistrationReportingService service;

  public AdmissionsRegistrationReportingController(AdmissionsRegistrationReportingService service) {
    this.service = service;
  }

  @GetMapping
  @PreAuthorize("@studentRecordsRbac.has(authentication, 'STUDENT_RECORDS_REPORT_READ')")
  public List<AdmissionsRegistrationOutcome> outcomes() {
    return service.outcomes();
  }
}
