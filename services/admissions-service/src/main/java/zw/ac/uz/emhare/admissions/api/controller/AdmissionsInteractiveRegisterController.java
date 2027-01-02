package zw.ac.uz.emhare.admissions.api.controller;

import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import zw.ac.uz.emhare.admissions.application.AdmissionOfferSummary;
import zw.ac.uz.emhare.admissions.application.AdmissionRequirementSetSummary;
import zw.ac.uz.emhare.admissions.application.AdmissionsInteractiveRegister;
import zw.ac.uz.emhare.admissions.application.AdmissionsInteractiveRegister.Programme;
import zw.ac.uz.emhare.admissions.application.AdmissionsInteractiveRegister.Result;
import zw.ac.uz.emhare.admissions.application.ApplicantApplicationWorkspaceViews.*;
import zw.ac.uz.emhare.admissions.application.ApplicationStartOptionsSummary.ApplicationTypeOption;
import zw.ac.uz.emhare.admissions.application.ApplicationSummary;
import zw.ac.uz.emhare.admissions.integration.CoreIdentityClient;
import zw.ac.uz.emhare.common.security.permission.*;

/**
 * @author Tinashe K
 */
@RestController
@RequestMapping("/api/admissions")
@PermissionGroup(code = "ADMISSIONS_SELECTION_AND_OFFERS", name = "Selection and offers")
public class AdmissionsInteractiveRegisterController {
  private final AdmissionsInteractiveRegister register;
  private final CoreIdentityClient identity;

  public AdmissionsInteractiveRegisterController(
      AdmissionsInteractiveRegister register, CoreIdentityClient identity) {
    this.register = register;
    this.identity = identity;
  }

  @SelfServiceEndpoint
  @GetMapping("/registers/myApplications")
  public Result<ApplicationSummary> applications(
      Authentication authentication, @RequestParam Map<String, String> params) {
    return register.applications(identity.syncCurrentUser(authentication).user().id(), params);
  }

  @SelfServiceEndpoint
  @GetMapping("/registers/myOffers")
  public Result<AdmissionOfferSummary> offers(
      Authentication authentication, @RequestParam Map<String, String> params) {
    return register.offers(identity.syncCurrentUser(authentication).user().id(), params);
  }

  @RequiresPermission(
      value = "ADMISSIONS_APPLICATION_REVIEW",
      name = "Review applications",
      scopes = {"INSTITUTION", "ACADEMIC_UNIT"})
  @GetMapping("/registers/requirementSets")
  public Result<AdmissionRequirementSetSummary> requirements(
      @RequestParam Map<String, String> params) {
    return register.requirements(params);
  }

  @RequiresPermission(
      value = "ADMISSIONS_SETUP_MANAGE",
      name = "Manage admissions setup",
      risk = PermissionRisk.ELEVATED)
  @GetMapping("/registers/examBodies")
  public Result<
          zw.ac.uz.emhare.admissions.application.QualificationReferenceDataService.ExamBodyOption>
      managedExamBodies(@RequestParam Map<String, String> params) {
    return register.managedExamBodies(params);
  }

  @RequiresPermission(
      value = "ADMISSIONS_SETUP_MANAGE",
      name = "Manage admissions setup",
      risk = PermissionRisk.ELEVATED)
  @GetMapping("/registers/subjects")
  public Result<SubjectReferenceOption> managedSubjects(@RequestParam Map<String, String> params) {
    return register.subjects(params, false);
  }

  @RequiresPermission(
      value = "ADMISSIONS_SETUP_MANAGE",
      name = "Manage admissions setup",
      risk = PermissionRisk.ELEVATED)
  @GetMapping("/registers/grades")
  public Result<GradeReferenceOption> managedGrades(@RequestParam Map<String, String> params) {
    return register.grades(params);
  }

  @PublicEndpoint("Shared reference data without personal records.")
  @PreAuthorize("isAuthenticated()")
  @GetMapping("/lookups/subjects")
  public Result<SubjectReferenceOption> subjects(@RequestParam Map<String, String> params) {
    return register.subjects(params, true);
  }

  @PublicEndpoint("Shared reference data without personal records.")
  @PreAuthorize("isAuthenticated()")
  @GetMapping("/lookups/examBodies")
  public Result<ReferenceOption> bodies(@RequestParam Map<String, String> params) {
    return register.examBodies(params);
  }

  @SelfServiceEndpoint
  @GetMapping("/lookups/myProgrammes")
  public Result<Programme> myProgrammes(
      Authentication authentication, @RequestParam Map<String, String> params) {
    return register.programmes(identity.syncCurrentUser(authentication).user().id(), params);
  }

  @SelfServiceEndpoint
  @GetMapping("/lookups/myRoute")
  public ApplicationTypeOption myRoute(
      Authentication authentication, @RequestParam java.util.UUID applicationId) {
    return register.myRoute(identity.syncCurrentUser(authentication).user().id(), applicationId);
  }

  @PreAuthorize(
      "hasAuthority('PERM_ADMISSIONS_APPLICATION_REVIEW') or"
          + " (hasAuthority('PERM_ADMISSIONS_CASE_READ') and"
          + " hasAuthority('PERM_ADMISSIONS_DRAFT_ASSIST'))")
  @DeclaresPermissions({
    "ADMISSIONS_APPLICATION_REVIEW",
    "ADMISSIONS_CASE_READ",
    "ADMISSIONS_DRAFT_ASSIST"
  })
  @GetMapping("/lookups/assistedProgrammes")
  public Result<Programme> assistedProgrammes(@RequestParam Map<String, String> params) {
    return register.programmes(null, params);
  }

  @RequiresPermission(
      value = "ADMISSIONS_PROGRAMME_ASSIGN",
      name = "Assign a programme to an application",
      risk = PermissionRisk.ELEVATED)
  @GetMapping("/lookups/assignableProgrammes")
  public Result<Programme> assignableProgrammes(@RequestParam Map<String, String> params) {
    return register.programmes(null, params, true);
  }

  @PublicEndpoint("Shared reference data without personal records.")
  @PreAuthorize("isAuthenticated()")
  @GetMapping("/lookups/startAvailability")
  public AdmissionsInteractiveRegister.Availability availability(
      @RequestParam String applicantCategoryCode) {
    return register.availability(applicantCategoryCode);
  }

  @SelfServiceEndpoint
  @GetMapping("/lookups/startTypes")
  public Result<ApplicationTypeOption> startTypes(@RequestParam Map<String, String> params) {
    return register.startTypes(params);
  }

  @SelfServiceEndpoint
  @GetMapping("/lookups/startIntakes")
  public zw.ac.uz.emhare.admissions.integration.AcademicSetupCatalogueClient.LookupPage<
          zw.ac.uz.emhare.admissions.integration.http.AcademicSetupHttpService.OpenIntake>
      startIntakes(Authentication authentication, @RequestParam Map<String, String> params) {
    return register.startIntakes(identity.syncCurrentUser(authentication).user().id(), params);
  }

  public record Grade(String id, String name, boolean pass, java.math.BigDecimal points) {}

  @PublicEndpoint("Shared reference data without personal records.")
  @PreAuthorize("isAuthenticated()")
  @GetMapping("/lookups/grades")
  public Result<Grade> grades(@RequestParam Map<String, String> params) {
    var page = register.grades(params);
    return new Result<>(
        page.items().stream()
            .map(row -> new Grade(row.grade(), row.grade(), row.pass(), row.points()))
            .toList(),
        page.totalElements());
  }
}
