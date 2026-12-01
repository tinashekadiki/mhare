package zw.ac.uz.emhare.studentrecords.api.controller;

import java.util.List;
import java.util.Set;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Code-owned Student Records semantic-capability manifest for Core aggregation. @author Tinashe K
 */
@RestController
@RequestMapping("/api/student-records/authorization")
public class StudentRecordsAuthorizationCapabilityController {

  @GetMapping("/capability-manifest")
  @PreAuthorize("@studentRecordsRbac.has(authentication, 'CORE_AUTHORIZATION_SYNC')")
  public CapabilityManifest capabilityManifest() {
    return new CapabilityManifest(
        "STUDENT_RECORDS",
        "2026.09.02",
        List.of(
            capability(
                "STUDENT_RECORDS_PROFILE_READ",
                "Read student profiles",
                "Inspect the institution student register and lifecycle history.",
                "ELEVATED"),
            capability(
                "STUDENT_RECORDS_LIFECYCLE_REQUEST",
                "Request student lifecycle changes",
                "Request governed student status and type changes.",
                "ELEVATED"),
            capability(
                "STUDENT_RECORDS_LIFECYCLE_APPROVE",
                "Approve student lifecycle changes",
                "Independently approve or reject student status and type changes.",
                "CRITICAL"),
            capability(
                "STUDENT_RECORDS_CONVERSION_MANAGE",
                "Manage student conversions",
                "Inspect and retry accepted-offer conversion into Student Records.",
                "ELEVATED"),
            capability(
                "STUDENT_RECORDS_REGISTRATION_MANAGE",
                "Manage student registration",
                "Create, inspect, confirm, reject, or cancel governed registrations.",
                "CRITICAL"),
            capability(
                "STUDENT_RECORDS_REGISTRATION_ACADEMIC_REVIEW",
                "Review registrations academically",
                "Perform compatibility review of historical registration cases.",
                "ELEVATED"),
            capability(
                "STUDENT_RECORDS_REGISTRATION_WINDOW_MANAGE",
                "Manage registration windows",
                "Create and retire scoped normal, late, add/drop, and amendment windows.",
                "ELEVATED"),
            capability(
                "STUDENT_RECORDS_REGISTRATION_WINDOW_APPROVE",
                "Approve registration windows",
                "Independently activate governed registration-window policies.",
                "CRITICAL"),
            capability(
                "STUDENT_RECORDS_REGISTRATION_OVERRIDE_REQUEST",
                "Request registration overrides",
                "Request a reasoned, scoped, and time-bound registration rule bypass.",
                "ELEVATED"),
            capability(
                "STUDENT_RECORDS_REGISTRATION_OVERRIDE_APPROVE",
                "Approve registration overrides",
                "Independently approve or reject registration rule bypasses.",
                "CRITICAL"),
            capability(
                "STUDENT_RECORDS_TRANSFER_READ",
                "Read programme transfers",
                "Inspect the paginated programme-transfer register and preserved enrolment history.",
                "STANDARD"),
            capability(
                "STUDENT_RECORDS_TRANSFER_REQUEST",
                "Request programme transfers",
                "Request a programme change with equivalence and effective-date evidence.",
                "ELEVATED"),
            capability(
                "STUDENT_RECORDS_TRANSFER_DEPARTMENT_DECIDE",
                "Decide department transfer reviews",
                "Recommend or reject the current or target department stage of a transfer.",
                "ELEVATED"),
            capability(
                "STUDENT_RECORDS_TRANSFER_FACULTY_DECIDE",
                "Decide faculty transfer approvals",
                "Approve or reject the current or target faculty stage of a transfer.",
                "CRITICAL"),
            capability(
                "STUDENT_RECORDS_TRANSFER_CREDIT_EVALUATE",
                "Evaluate transfer credits",
                "Record Registry credit and Module-equivalence evaluation evidence.",
                "CRITICAL"),
            capability(
                "STUDENT_RECORDS_TRANSFER_EXECUTE",
                "Execute approved programme transfers",
                "Make the final Registry decision and atomically create the successor enrolment.",
                "CRITICAL"),
            capability(
                "STUDENT_RECORDS_AMENDMENT_REQUEST",
                "Request registration amendments",
                "Request an immutable add, drop, carry, or repeat registration correction.",
                "ELEVATED"),
            capability(
                "STUDENT_RECORDS_AMENDMENT_APPROVE",
                "Approve registration amendments",
                "Independently approve closed-window or rule-bypassing amendments.",
                "CRITICAL"),
            capability(
                "STUDENT_RECORDS_REPORT_READ",
                "Read Student Records reports",
                "Inspect registration and conversion reporting projections.",
                "STANDARD"),
            capability(
                "STUDENT_RECORDS_CURRICULUM_USAGE_READ",
                "Read curriculum registration usage",
                "Check whether a curriculum Module is used by registration records.",
                "STANDARD"),
            capability(
                "STUDENT_RECORDS_ID_CARD_MANAGE",
                "Manage student identity cards",
                "Request and inspect versioned official student identity cards.",
                "ELEVATED")));
  }

  private Capability capability(String code, String name, String description, String riskLevel) {
    return new Capability(code, name, description, riskLevel, Set.of("INSTITUTION"));
  }

  public record CapabilityManifest(
      String serviceCode, String manifestVersion, List<Capability> capabilities) {}

  public record Capability(
      String code,
      String name,
      String description,
      String riskLevel,
      Set<String> allowedScopeTypes) {}
}
