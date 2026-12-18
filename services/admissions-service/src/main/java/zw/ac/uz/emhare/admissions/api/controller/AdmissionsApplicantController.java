package zw.ac.uz.emhare.admissions.api.controller;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import zw.ac.uz.emhare.admissions.*;
import zw.ac.uz.emhare.admissions.api.model.*;
import zw.ac.uz.emhare.admissions.application.AdmissionsApplicantService;
import zw.ac.uz.emhare.admissions.application.ApplicantViews.ApplicantDetails;
import zw.ac.uz.emhare.admissions.application.ApplicantViews.ApplicantRegisterPage;
import zw.ac.uz.emhare.admissions.application.command.*;
import zw.ac.uz.emhare.admissions.application.command.UpdateApplicantProfileCommand;
import zw.ac.uz.emhare.admissions.integration.CoreIdentityClient;
import zw.ac.uz.emhare.common.security.permission.DeclaresPermissions;
import zw.ac.uz.emhare.common.security.permission.PermissionGroup;

/**
 * Staff applicant profile register. Applicant creation remains an authenticated self-service
 * action. @author Tinashe K
 */
@Validated
@RestController
@PermissionGroup(code = "ADMISSIONS_APPLICANTS", name = "Applicants")
@RequestMapping("/api/admissions/applicants")
public class AdmissionsApplicantController {

  private final AdmissionsApplicantService admissionsApplicantService;
  private final CoreIdentityClient coreIdentityClient;

  public AdmissionsApplicantController(
      AdmissionsApplicantService admissionsApplicantService,
      CoreIdentityClient coreIdentityClient) {
    this.admissionsApplicantService = admissionsApplicantService;
    this.coreIdentityClient = coreIdentityClient;
  }

  @PreAuthorize(
      "hasAnyAuthority('PERM_ADMISSIONS_CASE_READ', 'PERM_ADMISSIONS_APPLICATION_REVIEW')")
  @DeclaresPermissions({"ADMISSIONS_CASE_READ", "ADMISSIONS_APPLICATION_REVIEW"})
  @GetMapping
  public ApplicantRegisterPage listApplicants(
      @RequestParam(name = "search", defaultValue = "") @Size(max = 200) String search,
      @RequestParam(name = "category", required = false) @Size(max = 30) String category,
      @RequestParam(name = "applicationStatus", required = false) @Size(max = 30) String applicationStatus,
      @RequestParam(name = "page", defaultValue = "0") @Min(0) int page,
      @RequestParam(name = "size", defaultValue = "25") @Min(1) @Max(100) int size,
      @RequestParam java.util.Map<String, String> columns) {
    return admissionsApplicantService.listApplicants(
        search, category, applicationStatus, page, size, columns);
  }

  @PreAuthorize(
      "hasAnyAuthority('PERM_ADMISSIONS_CASE_READ', 'PERM_ADMISSIONS_APPLICATION_REVIEW')")
  @DeclaresPermissions({"ADMISSIONS_CASE_READ", "ADMISSIONS_APPLICATION_REVIEW"})
  @GetMapping("/{applicantId}")
  public ApplicantDetails getApplicant(@PathVariable("applicantId") UUID applicantId) {
    return admissionsApplicantService.getApplicant(applicantId);
  }

  @PreAuthorize(
      "hasAnyAuthority('PERM_ADMISSIONS_APPLICANT_CORRECT', 'PERM_ADMISSIONS_APPLICATION_REVIEW')")
  @DeclaresPermissions({"ADMISSIONS_APPLICANT_CORRECT", "ADMISSIONS_APPLICATION_REVIEW"})
  @PutMapping("/{applicantId}")
  public ApplicantDetails correctApplicant(
      Authentication authentication,
      @PathVariable("applicantId") UUID applicantId,
      @Valid @RequestBody UpdateApplicantProfileRequest request) {
    UUID actorUserId = coreIdentityClient.syncCurrentUser(authentication).user().id();
    return admissionsApplicantService.correctApplicant(
        applicantId,
        new UpdateApplicantProfileCommand(
            request.applicantCategoryCode(),
            request.titleCode(),
            request.firstName(),
            request.middleNames(),
            request.lastName(),
            request.dateOfBirth(),
            request.genderCode(),
            request.maritalStatusCode(),
            request.nationalIdNumber(),
            request.passportNumber(),
            request.countryId(),
            request.nationalityCountryId(),
            request.placeOfBirth(),
            request.disabilityStatusCode(),
            request.specialNeeds(),
            request.sponsorTypeCode(),
            request.staffSponsorship(),
            request.primaryEmail(),
            request.primaryPhone(),
            request.postalAddress(),
            request.residentialAddress(),
            request.changeReason(),
            request.expectedVersion()));
  }
}
