package zw.ac.uz.emhare.admissions.api.controller;

import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import zw.ac.uz.emhare.admissions.*;
import zw.ac.uz.emhare.admissions.api.model.*;
import zw.ac.uz.emhare.admissions.application.AdmissionsDocumentService;
import zw.ac.uz.emhare.admissions.application.AdmissionsDocumentViews.AcademicUnitApplicationDocumentEntry;
import zw.ac.uz.emhare.admissions.application.AdmissionsDocumentViews.ApplicationDocumentRegister;
import zw.ac.uz.emhare.admissions.application.AdmissionsDocumentViews.DocumentRequirementSummary;
import zw.ac.uz.emhare.admissions.integration.CoreIdentityClient;
import zw.ac.uz.emhare.common.security.permission.PermissionGroup;
import zw.ac.uz.emhare.common.security.permission.PermissionRisk;
import zw.ac.uz.emhare.common.security.permission.PublicEndpoint;
import zw.ac.uz.emhare.common.security.permission.RequiresPermission;
import zw.ac.uz.emhare.common.security.permission.SelfServiceEndpoint;

/**
 * @author Tinashe K
 */
@RestController
@PermissionGroup(code = "ADMISSIONS_DOCUMENTS", name = "Admissions documents")
@RequestMapping("/api/admissions")
public class AdmissionsDocumentController {
  private final AdmissionsDocumentService documentService;
  private final CoreIdentityClient coreIdentityClient;

  public AdmissionsDocumentController(
      AdmissionsDocumentService documentService, CoreIdentityClient coreIdentityClient) {
    this.documentService = documentService;
    this.coreIdentityClient = coreIdentityClient;
  }

  @PublicEndpoint("Public or token-based endpoint; unchanged by ADR-0023.")
  @GetMapping("/application-types/{applicationTypeId}/document-requirements")
  public List<DocumentRequirementSummary> requirements(@PathVariable UUID applicationTypeId) {
    return documentService.requirements(applicationTypeId);
  }

  @RequiresPermission(
      value = "ADMISSIONS_SETUP_MANAGE",
      name = "Manage admissions setup",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/application-types/{applicationTypeId}/document-requirements")
  @ResponseStatus(HttpStatus.CREATED)
  public DocumentRequirementSummary createRequirement(
      @PathVariable UUID applicationTypeId,
      @Valid @RequestBody CreateDocumentRequirementRequest request) {
    return documentService.createRequirement(
        applicationTypeId,
        request.requirementCode(),
        request.requirementName(),
        request.required(),
        request.sortOrder());
  }

  @SelfServiceEndpoint
  @GetMapping("/applications/{applicationId}/documents/mine")
  public ApplicationDocumentRegister applicantRegister(
      Authentication authentication, @PathVariable UUID applicationId) {
    UUID applicantUserId = coreIdentityClient.syncCurrentUser(authentication).user().id();
    return documentService.applicantRegister(applicationId, applicantUserId);
  }

  @org.springframework.security.access.prepost.PreAuthorize(
      "@admissionEligibility.canApply(authentication)")
  @zw.ac.uz.emhare.common.security.permission.ScopedPermission(
      value = "ADMISSIONS_APPLICATION_APPLY",
      name = "Apply for admission",
      scopes = {"SELF"})
  @PostMapping("/applications/{applicationId}/documents")
  @ResponseStatus(HttpStatus.CREATED)
  public ApplicationDocumentRegister linkDocument(
      Authentication authentication,
      @PathVariable UUID applicationId,
      @Valid @RequestBody LinkApplicationDocumentRequest request) {
    UUID applicantUserId = coreIdentityClient.syncCurrentUser(authentication).user().id();
    return documentService.linkApplicantDocument(
        applicationId, applicantUserId, request.documentId(), request.requirementCode());
  }

  @RequiresPermission(
      value = "ADMISSIONS_APPLICATION_REVIEW",
      name = "Review applications",
      scopes = {"INSTITUTION", "ACADEMIC_UNIT"})
  @GetMapping("/applications/{applicationId}/documents")
  public ApplicationDocumentRegister staffRegister(@PathVariable UUID applicationId) {
    return documentService.staffRegister(applicationId);
  }

  @org.springframework.security.access.prepost.PreAuthorize(
      "hasAuthority('PERM_DOCUMENTS_RESEARCH_APPLICATION_EVIDENCE_VERIFY')")
  @zw.ac.uz.emhare.common.security.permission.DeclaresPermissions(
      "DOCUMENTS_RESEARCH_APPLICATION_EVIDENCE_VERIFY")
  @GetMapping("/applications/{applicationId}/documents/{documentId}/research-verification-access")
  public boolean researchVerificationAccess(
      @PathVariable UUID applicationId, @PathVariable UUID documentId) {
    return documentService.isCurrentResearchEvidence(applicationId, documentId);
  }

  @RequiresPermission(
      value = "ADMISSIONS_APPLICATION_REVIEW",
      name = "Review applications",
      scopes = {"INSTITUTION", "ACADEMIC_UNIT"})
  @GetMapping("/academic-units/{academicUnitId}/documents")
  public List<AcademicUnitApplicationDocumentEntry> academicUnitRegister(
      @PathVariable UUID academicUnitId) {
    return documentService.academicUnitRegister(academicUnitId);
  }
}
