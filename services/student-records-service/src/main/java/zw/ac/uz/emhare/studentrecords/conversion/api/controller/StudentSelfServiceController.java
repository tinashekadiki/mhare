package zw.ac.uz.emhare.studentrecords.conversion.api.controller;

import jakarta.validation.Valid;
import java.util.Map;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import zw.ac.uz.emhare.common.security.permission.SelfServiceEndpoint;
import zw.ac.uz.emhare.studentrecords.conversion.*;
import zw.ac.uz.emhare.studentrecords.conversion.StudentSelfServiceService;
import zw.ac.uz.emhare.studentrecords.conversion.StudentWorkspaceSummary;
import zw.ac.uz.emhare.studentrecords.conversion.api.model.*;
import zw.ac.uz.emhare.studentrecords.integration.CoreIdentityClient;

/**
 * @author Tinashe K
 */
@RestController
@RequestMapping("/api/student-records/me")
public class StudentSelfServiceController {

  private final StudentSelfServiceService studentSelfService;
  private final CoreIdentityClient coreIdentityClient;

  public StudentSelfServiceController(
      StudentSelfServiceService studentSelfService, CoreIdentityClient coreIdentityClient) {
    this.studentSelfService = studentSelfService;
    this.coreIdentityClient = coreIdentityClient;
  }

  @PreAuthorize("hasAuthority('ROLE_student')")
  @SelfServiceEndpoint
  @GetMapping
  public StudentWorkspaceSummary workspace(Authentication authentication) {
    return studentSelfService.workspaceForUser(actor(authentication));
  }

  @PreAuthorize("hasAuthority('ROLE_student')")
  @SelfServiceEndpoint
  @PutMapping("/profile")
  public StudentWorkspaceSummary updateProfile(
      Authentication authentication, @Valid @RequestBody StudentContactUpdateRequest request) {
    return studentSelfService.updateContactAndWellbeing(actor(authentication), request);
  }

  @PreAuthorize("hasAuthority('ROLE_student')")
  @SelfServiceEndpoint
  @PutMapping("/photo")
  public StudentWorkspaceSummary linkPhoto(
      Authentication authentication, @Valid @RequestBody StudentPhotoLinkRequest request) {
    return studentSelfService.linkVerifiedPhoto(actor(authentication), request);
  }

  @PreAuthorize("hasAuthority('ROLE_student')")
  @SelfServiceEndpoint
  @GetMapping("/lookups/programmeEnrolments")
  public StudentSelfServiceService.EnrolmentPage activeEnrolments(
      Authentication authentication, @RequestParam Map<String, String> params) {
    return studentSelfService.enrolments(actor(authentication), true, params);
  }

  @PreAuthorize("hasAuthority('ROLE_student')")
  @SelfServiceEndpoint
  @GetMapping("/registers/programmeEnrolments")
  public StudentSelfServiceService.EnrolmentPage enrolments(
      Authentication authentication, @RequestParam Map<String, String> params) {
    return studentSelfService.enrolments(actor(authentication), false, params);
  }

  private UUID actor(Authentication authentication) {
    return coreIdentityClient.syncCurrentUserId(authentication);
  }
}
