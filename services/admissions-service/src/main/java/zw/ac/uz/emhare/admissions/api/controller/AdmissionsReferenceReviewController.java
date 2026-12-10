package zw.ac.uz.emhare.admissions.api.controller;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import zw.ac.uz.emhare.admissions.application.ApplicantRefereeInvitationService;
import zw.ac.uz.emhare.admissions.domain.model.RefereeVerificationStatus;
import zw.ac.uz.emhare.admissions.integration.CoreIdentityClient;
import zw.ac.uz.emhare.common.security.permission.DeclaresPermissions;
import zw.ac.uz.emhare.common.security.permission.PermissionGroup;

/** Staff review of the current confidential response for one application. @author Tinashe K */
@RestController
@RequestMapping("/api/admissions/applications/{applicationId}/reference-invitations/{invitationId}")
@PermissionGroup(code = "ADMISSIONS_APPLICANT_WORKSPACE", name = "Applicant workspace")
public class AdmissionsReferenceReviewController {
  private final ApplicantRefereeInvitationService references;
  private final CoreIdentityClient core;

  public AdmissionsReferenceReviewController(
      ApplicantRefereeInvitationService references, CoreIdentityClient core) {
    this.references = references;
    this.core = core;
  }

  public record ReviewRequest(
      @NotNull RefereeVerificationStatus decision,
      @Size(max = 1000) String note,
      @NotNull @PositiveOrZero Long expectedVersion) {}

  public record FollowUpRequest(@NotNull @PositiveOrZero Long expectedVersion) {}

  private static final String REVIEW =
      "hasAuthority('PERM_ADMISSIONS_APPLICATION_REVIEW') or (hasAuthority('PERM_ADMISSIONS_CASE_READ') and hasAuthority('PERM_ADMISSIONS_REFERENCE_VERIFY'))";

  @PostMapping("/review")
  @PreAuthorize(REVIEW)
  @DeclaresPermissions({
    "ADMISSIONS_CASE_READ",
    "ADMISSIONS_REFERENCE_VERIFY",
    "ADMISSIONS_APPLICATION_REVIEW"
  })
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void review(
      Authentication authentication,
      @PathVariable UUID applicationId,
      @PathVariable UUID invitationId,
      @RequestBody @Valid ReviewRequest request) {
    references.review(
        applicationId,
        invitationId,
        request.expectedVersion(),
        request.decision(),
        request.note(),
        core.syncCurrentUser(authentication).user().id());
  }

  @PostMapping("/follow-up")
  @PreAuthorize(REVIEW)
  @DeclaresPermissions({
    "ADMISSIONS_CASE_READ",
    "ADMISSIONS_REFERENCE_VERIFY",
    "ADMISSIONS_APPLICATION_REVIEW"
  })
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void followUp(
      @PathVariable UUID applicationId,
      @PathVariable UUID invitationId,
      @RequestBody @Valid FollowUpRequest request) {
    references.followUp(applicationId, invitationId, request.expectedVersion());
  }
}
