package zw.ac.uz.emhare.studentrecords.api.controller;

import static zw.ac.uz.emhare.common.persistence.CompactRecord.field;

import jakarta.persistence.EntityManager;
import java.util.Map;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import zw.ac.uz.emhare.common.persistence.CompactRecord;
import zw.ac.uz.emhare.common.security.permission.DeclaresPermissions;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.ReturningStudentReview;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentConversionRequest;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentProfile;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentProgrammeEnrolment;
import zw.ac.uz.emhare.studentrecords.identitycard.domain.model.StudentIdentityCard;
import zw.ac.uz.emhare.studentrecords.lifecycle.domain.model.StudentLifecycleChangeRequest;
import zw.ac.uz.emhare.studentrecords.registration.amendment.domain.model.RegistrationAmendment;
import zw.ac.uz.emhare.studentrecords.registration.domain.model.RegistrationModule;
import zw.ac.uz.emhare.studentrecords.registration.domain.model.RegistrationSession;
import zw.ac.uz.emhare.studentrecords.registration.governance.domain.model.RegistrationOverride;
import zw.ac.uz.emhare.studentrecords.registration.governance.domain.model.RegistrationWindow;
import zw.ac.uz.emhare.studentrecords.reporting.registration.domain.model.RegistrationReportRequest;
import zw.ac.uz.emhare.studentrecords.transfer.domain.model.ProgrammeTransferDecision;
import zw.ac.uz.emhare.studentrecords.transfer.domain.model.ProgrammeTransferRequest;

/** Details and recorded revisions for the service's administrative registers. @author Tinashe K */
@RestController
@Transactional(readOnly = true)
@RequestMapping("/api/student-records/compact-records")
public class CompactRegisterController {
  private static final Map<String, CompactRecord> RECORDS =
      Map.ofEntries(
          Map.entry(
              "student-identity-cards",
              CompactRecord.of(
                  StudentIdentityCard.class,
                  "Student identity card",
                  field("Card number", StudentIdentityCard::getCardNumber),
                  field("Student number", StudentIdentityCard::getStudentNumber),
                  field("Programme", StudentIdentityCard::getProgrammeName),
                  field("Status", StudentIdentityCard::getStatus),
                  field("Issued on", StudentIdentityCard::getIssueDate),
                  field("Expires on", StudentIdentityCard::getExpiryDate))),
          Map.entry(
              "students",
              CompactRecord.of(
                  StudentProfile.class,
                  "Student",
                  field("First name", StudentProfile::getFirstName),
                  field("Student number", StudentProfile::getStudentNumber),
                  field("Last name", StudentProfile::getLastName),
                  field("Middle names", StudentProfile::getMiddleNames),
                  field("Status", StudentProfile::getStatus),
                  field("Gender code", StudentProfile::getGenderCode),
                  field("Disability status code", StudentProfile::getDisabilityStatusCode),
                  field("Activated at", StudentProfile::getActivatedAt),
                  field("Student type", StudentProfile::getStudentType),
                  field("Next of kin name", StudentProfile::getNextOfKinName))),
          Map.entry(
              "student-enrolments",
              CompactRecord.of(
                  StudentProgrammeEnrolment.class,
                  "Student programme enrolment",
                  field("Programme name", StudentProgrammeEnrolment::getProgrammeName),
                  field("Programme code", StudentProgrammeEnrolment::getProgrammeCode),
                  field("Status", StudentProgrammeEnrolment::getStatus),
                  field("Commencement date", StudentProgrammeEnrolment::getCommencementDate),
                  field("Approved at", StudentProgrammeEnrolment::getApprovedAt))),
          Map.entry(
              "student-lifecycle-requests",
              CompactRecord.of(
                  StudentLifecycleChangeRequest.class,
                  "Student lifecycle request",
                  field("Request type", StudentLifecycleChangeRequest::getRequestType),
                  field("Requested status", StudentLifecycleChangeRequest::getRequestedStatus),
                  field(
                      "Requested student type",
                      StudentLifecycleChangeRequest::getRequestedStudentType),
                  field("Effective from", StudentLifecycleChangeRequest::getEffectiveFrom),
                  field("Effective until", StudentLifecycleChangeRequest::getEffectiveUntil),
                  field("Request status", StudentLifecycleChangeRequest::getRequestStatus),
                  field("Requested at", StudentLifecycleChangeRequest::getRequestedAt),
                  field("Decided at", StudentLifecycleChangeRequest::getDecidedAt),
                  field("Applied at", StudentLifecycleChangeRequest::getAppliedAt))),
          Map.entry(
              "student-conversions",
              CompactRecord.of(
                  StudentConversionRequest.class,
                  "Student conversion",
                  field("Status", StudentConversionRequest::getStatus),
                  field(
                      "Finance provisioning status",
                      StudentConversionRequest::getFinanceProvisioningStatus),
                  field(
                      "Portal provisioning status",
                      StudentConversionRequest::getPortalProvisioningStatus),
                  field("Requested at", StudentConversionRequest::getRequestedAt),
                  field("Completed at", StudentConversionRequest::getCompletedAt),
                  field("Retry count", StudentConversionRequest::getRetryCount),
                  field("Last retry at", StudentConversionRequest::getLastRetryAt))),
          Map.entry(
              "returning-student-reviews",
              CompactRecord.of(
                  ReturningStudentReview.class,
                  "Returning student review",
                  field("Review resolved", ReturningStudentReview::resolved),
                  field("Student number", ReturningStudentReview::verifiedNumber))),
          Map.entry(
              "student-registrations",
              CompactRecord.of(
                  RegistrationSession.class,
                  "Student registration",
                  field("Status", RegistrationSession::getStatus),
                  field("Registration number", RegistrationSession::getRegistrationNumber),
                  field(
                      "Finance clearance requested",
                      registration -> registration.getFinancialClearanceRequestSequence() > 0),
                  field("Academic period code", RegistrationSession::getAcademicPeriodCode),
                  field("Academic period name", RegistrationSession::getAcademicPeriodName),
                  field(
                      "Academic period starts on", RegistrationSession::getAcademicPeriodStartsOn),
                  field("Academic period ends on", RegistrationSession::getAcademicPeriodEndsOn),
                  field("Programme period number", RegistrationSession::getProgrammePeriodNumber),
                  field(
                      "Owning academic unit code", RegistrationSession::getOwningAcademicUnitCode),
                  field(
                      "Owning academic unit name", RegistrationSession::getOwningAcademicUnitName),
                  field("Programme level code", RegistrationSession::getProgrammeLevelCode))),
          Map.entry(
              "registered-modules",
              CompactRecord.of(
                  RegistrationModule.class,
                  "Registered Module",
                  field("Module name", RegistrationModule::getModuleName),
                  field("Module code", RegistrationModule::getModuleCode),
                  field("Sort order", RegistrationModule::getSortOrder),
                  field("Curriculum module type", RegistrationModule::getCurriculumModuleType),
                  field("Credit value", RegistrationModule::getCreditValue),
                  field("Minimum mark required", RegistrationModule::getMinimumMarkRequired),
                  field("Selection source", RegistrationModule::getSelectionSource))),
          Map.entry(
              "registration-windows",
              CompactRecord.of(
                  RegistrationWindow.class,
                  "Registration window",
                  field("Name", RegistrationWindow::getName),
                  field("Code", RegistrationWindow::getCode),
                  field("Status", RegistrationWindow::getStatus),
                  field("Window type", RegistrationWindow::getWindowType),
                  field("Opens at", RegistrationWindow::getOpensAt),
                  field("Closes at", RegistrationWindow::getClosesAt),
                  field("Student type", RegistrationWindow::getStudentType),
                  field("Study stage", RegistrationWindow::getStudyStage),
                  field("Minimum module count", RegistrationWindow::getMinimumModuleCount),
                  field("Maximum module count", RegistrationWindow::getMaximumModuleCount))),
          Map.entry(
              "registration-overrides",
              CompactRecord.of(
                  RegistrationOverride.class,
                  "Registration override",
                  field("Status", RegistrationOverride::getStatus),
                  field("Rule code", RegistrationOverride::getRuleCode),
                  field("Scope type", RegistrationOverride::getScopeType),
                  field("Valid from", RegistrationOverride::getValidFrom),
                  field("Valid until", RegistrationOverride::getValidUntil),
                  field("Maximum uses", RegistrationOverride::getMaximumUses),
                  field("Consumed uses", RegistrationOverride::getConsumedUses),
                  field("Requested at", RegistrationOverride::getRequestedAt),
                  field("Decided at", RegistrationOverride::getDecidedAt),
                  field("Last consumed at", RegistrationOverride::getLastConsumedAt))),
          Map.entry(
              "registration-amendments",
              CompactRecord.of(
                  RegistrationAmendment.class,
                  "Registration amendment",
                  field("Status", RegistrationAmendment::getStatus),
                  field("Amendment number", RegistrationAmendment::getAmendmentNumber),
                  field("Eligibility checked at", RegistrationAmendment::getEligibilityCheckedAt),
                  field("Approval required", RegistrationAmendment::isApprovalRequired),
                  field("Requested at", RegistrationAmendment::getRequestedAt),
                  field("Decided at", RegistrationAmendment::getDecidedAt),
                  field("Applied at", RegistrationAmendment::getAppliedAt))),
          Map.entry(
              "programme-transfers",
              CompactRecord.of(
                  ProgrammeTransferRequest.class,
                  "Programme transfer",
                  field("Status", ProgrammeTransferRequest::getStatus),
                  field("Target programme code", ProgrammeTransferRequest::getTargetProgrammeCode),
                  field("Target programme name", ProgrammeTransferRequest::getTargetProgrammeName),
                  field(
                      "Source academic unit name",
                      ProgrammeTransferRequest::getSourceAcademicUnitName),
                  field(
                      "Target academic unit name",
                      ProgrammeTransferRequest::getTargetAcademicUnitName),
                  field("Source faculty name", ProgrammeTransferRequest::getSourceFacultyName),
                  field("Target faculty name", ProgrammeTransferRequest::getTargetFacultyName),
                  field("Same faculty", ProgrammeTransferRequest::isSameFaculty),
                  field("Transfer kind", ProgrammeTransferRequest::getTransferKind),
                  field(
                      "Requested specialisation",
                      ProgrammeTransferRequest::getRequestedSpecialisation))),
          Map.entry(
              "programme-transfer-decisions",
              CompactRecord.of(
                  ProgrammeTransferDecision.class,
                  "Programme transfer decision",
                  field("Status", ProgrammeTransferDecision::getStatus),
                  field("Decision stage", ProgrammeTransferDecision::getDecisionStage),
                  field("Stage order", ProgrammeTransferDecision::getStageOrder),
                  field("Required capability", ProgrammeTransferDecision::getRequiredCapability),
                  field("Decision at", ProgrammeTransferDecision::getDecisionAt))),
          Map.entry(
              "registration-report-requests",
              CompactRecord.of(
                  RegistrationReportRequest.class,
                  "Registration report request",
                  field("Status", RegistrationReportRequest::getStatus),
                  field("Report type", RegistrationReportRequest::getReportType),
                  field("Output format", RegistrationReportRequest::getOutputFormat),
                  field("Requested at", RegistrationReportRequest::getRequestedAt),
                  field("Completed at", RegistrationReportRequest::getCompletedAt))));

  private final EntityManager entityManager;

  public CompactRegisterController(EntityManager entityManager) {
    this.entityManager = entityManager;
  }

  @PreAuthorize("hasAnyAuthority('PERM_STUDENT_RECORDS_PROFILE_READ')")
  @DeclaresPermissions(
      existingOnly = true,
      value = {"STUDENT_RECORDS_PROFILE_READ"})
  @GetMapping("/{kind:students|student-enrolments|student-lifecycle-requests}/{id}")
  public CompactRecord.Result readStudents(
      @PathVariable String kind,
      @PathVariable UUID id,
      @RequestParam(defaultValue = "false") boolean audit) {
    return RECORDS.get(kind).read(entityManager, id, audit);
  }

  @PreAuthorize("hasAnyAuthority('PERM_STUDENT_RECORDS_CONVERSION_MANAGE')")
  @DeclaresPermissions(
      existingOnly = true,
      value = {"STUDENT_RECORDS_CONVERSION_MANAGE"})
  @GetMapping("/{kind:student-conversions|returning-student-reviews}/{id}")
  public CompactRecord.Result readStudentConversions(
      @PathVariable String kind,
      @PathVariable UUID id,
      @RequestParam(defaultValue = "false") boolean audit) {
    return RECORDS.get(kind).read(entityManager, id, audit);
  }

  @PreAuthorize(
      "hasAnyAuthority('PERM_STUDENT_RECORDS_REGISTRATION_MANAGE', 'PERM_STUDENT_RECORDS_REGISTRATION_ACADEMIC_REVIEW', 'PERM_STUDENT_RECORDS_AMENDMENT_REQUEST')")
  @DeclaresPermissions(
      existingOnly = true,
      value = {
        "STUDENT_RECORDS_REGISTRATION_MANAGE",
        "STUDENT_RECORDS_REGISTRATION_ACADEMIC_REVIEW",
        "STUDENT_RECORDS_AMENDMENT_REQUEST"
      })
  @GetMapping("/{kind:student-registrations|registered-modules}/{id}")
  public CompactRecord.Result readStudentRegistrations(
      @PathVariable String kind,
      @PathVariable UUID id,
      @RequestParam(defaultValue = "false") boolean audit) {
    return RECORDS.get(kind).read(entityManager, id, audit);
  }

  @PreAuthorize(
      "hasAnyAuthority('PERM_STUDENT_RECORDS_REGISTRATION_WINDOW_MANAGE', 'PERM_STUDENT_RECORDS_REGISTRATION_WINDOW_APPROVE', 'PERM_STUDENT_RECORDS_REGISTRATION_OVERRIDE_REQUEST', 'PERM_STUDENT_RECORDS_REGISTRATION_OVERRIDE_APPROVE')")
  @DeclaresPermissions(
      existingOnly = true,
      value = {
        "STUDENT_RECORDS_REGISTRATION_WINDOW_MANAGE",
        "STUDENT_RECORDS_REGISTRATION_WINDOW_APPROVE",
        "STUDENT_RECORDS_REGISTRATION_OVERRIDE_REQUEST",
        "STUDENT_RECORDS_REGISTRATION_OVERRIDE_APPROVE"
      })
  @GetMapping("/{kind:registration-windows}/{id}")
  public CompactRecord.Result readRegistrationWindows(
      @PathVariable String kind,
      @PathVariable UUID id,
      @RequestParam(defaultValue = "false") boolean audit) {
    return RECORDS.get(kind).read(entityManager, id, audit);
  }

  @PreAuthorize(
      "hasAnyAuthority('PERM_STUDENT_RECORDS_REGISTRATION_OVERRIDE_REQUEST', 'PERM_STUDENT_RECORDS_REGISTRATION_OVERRIDE_APPROVE')")
  @DeclaresPermissions(
      existingOnly = true,
      value = {
        "STUDENT_RECORDS_REGISTRATION_OVERRIDE_REQUEST",
        "STUDENT_RECORDS_REGISTRATION_OVERRIDE_APPROVE"
      })
  @GetMapping("/{kind:registration-overrides}/{id}")
  public CompactRecord.Result readRegistrationOverrides(
      @PathVariable String kind,
      @PathVariable UUID id,
      @RequestParam(defaultValue = "false") boolean audit) {
    return RECORDS.get(kind).read(entityManager, id, audit);
  }

  @PreAuthorize(
      "hasAnyAuthority('PERM_STUDENT_RECORDS_AMENDMENT_REQUEST', 'PERM_STUDENT_RECORDS_AMENDMENT_APPROVE')")
  @DeclaresPermissions(
      existingOnly = true,
      value = {"STUDENT_RECORDS_AMENDMENT_REQUEST", "STUDENT_RECORDS_AMENDMENT_APPROVE"})
  @GetMapping("/{kind:registration-amendments}/{id}")
  public CompactRecord.Result readRegistrationAmendments(
      @PathVariable String kind,
      @PathVariable UUID id,
      @RequestParam(defaultValue = "false") boolean audit) {
    return RECORDS.get(kind).read(entityManager, id, audit);
  }

  @PreAuthorize("hasAnyAuthority('PERM_STUDENT_RECORDS_TRANSFER_READ')")
  @DeclaresPermissions(
      existingOnly = true,
      value = {"STUDENT_RECORDS_TRANSFER_READ"})
  @GetMapping("/{kind:programme-transfers|programme-transfer-decisions}/{id}")
  public CompactRecord.Result readProgrammeTransfers(
      @PathVariable String kind,
      @PathVariable UUID id,
      @RequestParam(defaultValue = "false") boolean audit) {
    return RECORDS.get(kind).read(entityManager, id, audit);
  }

  @PreAuthorize("hasAnyAuthority('PERM_STUDENT_RECORDS_REPORT_READ')")
  @DeclaresPermissions(
      existingOnly = true,
      value = {"STUDENT_RECORDS_REPORT_READ"})
  @GetMapping("/{kind:registration-report-requests}/{id}")
  public CompactRecord.Result readRegistrationReportRequests(
      @PathVariable String kind,
      @PathVariable UUID id,
      @RequestParam(defaultValue = "false") boolean audit) {
    return RECORDS.get(kind).read(entityManager, id, audit);
  }

  @PreAuthorize("hasAuthority('PERM_STUDENT_RECORDS_ID_CARD_MANAGE')")
  @DeclaresPermissions(
      existingOnly = true,
      value = {"STUDENT_RECORDS_ID_CARD_MANAGE"})
  @GetMapping("/student-identity-cards/{id}")
  public CompactRecord.Result readStudentIdentityCard(
      @PathVariable UUID id, @RequestParam(defaultValue = "false") boolean audit) {
    return RECORDS.get("student-identity-cards").read(entityManager, id, audit);
  }
}
