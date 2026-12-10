package zw.ac.uz.emhare.admissions.api.controller;

import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import zw.ac.uz.emhare.admissions.*;
import zw.ac.uz.emhare.admissions.api.model.*;
import zw.ac.uz.emhare.admissions.application.ApplicantRefereeInvitationService;
import zw.ac.uz.emhare.admissions.application.ApplicantRefereeInvitationViews.PublicReferenceRequest;
import zw.ac.uz.emhare.admissions.application.command.SubmitReferenceCommand;
import zw.ac.uz.emhare.common.security.permission.PublicEndpoint;

/** Public token-protected referee reference endpoints. @author Tinashe K */
@RestController
@RequestMapping("/api/admissions/referee-references")
public class ApplicantRefereeReferenceController {

  private final ApplicantRefereeInvitationService invitationService;

  public ApplicantRefereeReferenceController(ApplicantRefereeInvitationService invitationService) {
    this.invitationService = invitationService;
  }

  @PublicEndpoint("Public or token-based endpoint; unchanged by ADR-0023.")
  @GetMapping("/{token}")
  public PublicReferenceRequest referenceRequest(@PathVariable("token") String token) {
    return invitationService.openReferenceRequest(token);
  }

  @PublicEndpoint("Public or token-based endpoint; unchanged by ADR-0023.")
  @PostMapping(value = "/{token}/letter", consumes = "multipart/form-data")
  public PublicReferenceRequest uploadLetter(
      @PathVariable String token,
      @org.springframework.web.bind.annotation.RequestPart("file")
          org.springframework.web.multipart.MultipartFile file) {
    return invitationService.uploadLetter(token, file.getResource());
  }

  @PublicEndpoint("One-time invitation to the named referee.")
  @PostMapping("/{token}")
  public PublicReferenceRequest submitReference(
      @PathVariable("token") String token, @Valid @RequestBody SubmitReferenceRequest request) {
    return invitationService.submitReference(
        token,
        new SubmitReferenceCommand(
            request.relationshipToApplicant(),
            request.yearsKnown(),
            request.recommendation(),
            request.comments(),
            request.declarationAccepted()));
  }
}
