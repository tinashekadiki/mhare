package zw.ac.uz.emhare.documentsreporting.document.api.controller;

import jakarta.validation.Valid;
import java.util.Map;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import zw.ac.uz.emhare.common.security.EmhareCurrentUserResolver;
import zw.ac.uz.emhare.common.security.permission.PermissionGroup;
import zw.ac.uz.emhare.common.security.permission.PermissionRisk;
import zw.ac.uz.emhare.common.security.permission.PublicEndpoint;
import zw.ac.uz.emhare.common.security.permission.RequiresPermission;
import zw.ac.uz.emhare.documentsreporting.document.*;
import zw.ac.uz.emhare.documentsreporting.document.api.model.*;
import zw.ac.uz.emhare.documentsreporting.document.api.model.DocumentResponses.DocumentDownload;
import zw.ac.uz.emhare.documentsreporting.document.api.model.DocumentResponses.DocumentSummary;
import zw.ac.uz.emhare.documentsreporting.document.api.model.DocumentResponses.RetryDocument;
import zw.ac.uz.emhare.documentsreporting.infrastructure.persistence.DocumentRegister;
import zw.ac.uz.emhare.documentsreporting.infrastructure.persistence.DocumentRegister.Counts;
import zw.ac.uz.emhare.documentsreporting.infrastructure.persistence.DocumentRegister.Page;
import zw.ac.uz.emhare.documentsreporting.integration.CoreIdentityClient;

/**
 * @author Tinashe K
 */
@RestController
@PermissionGroup(code = "DOCUMENTS_OFFICIAL_DOCUMENTS", name = "Official documents")
@RequestMapping("/api/documents")
public class OfficialDocumentController {

  private final DocumentRegister register;
  private final OfficialDocumentService documentService;
  private final CoreIdentityClient coreIdentityClient;
  private final EmhareCurrentUserResolver currentUserResolver;

  public OfficialDocumentController(
      DocumentRegister register,
      OfficialDocumentService documentService,
      CoreIdentityClient coreIdentityClient,
      EmhareCurrentUserResolver currentUserResolver) {
    this.register = register;
    this.documentService = documentService;
    this.coreIdentityClient = coreIdentityClient;
    this.currentUserResolver = currentUserResolver;
  }

  @RequiresPermission(value = "DOCUMENTS_OFFICIAL_READ", name = "Documents official read")
  @GetMapping
  public Page<DocumentSummary> documents(
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "25") int size,
      @RequestParam Map<String, String> parameters) {
    return register.official(page, size, parameters);
  }

  @RequiresPermission(value = "DOCUMENTS_OFFICIAL_READ", name = "Documents official read")
  @GetMapping("/counts")
  public Counts counts() {
    return register.officialCounts();
  }

  @RequiresPermission(value = "DOCUMENTS_OFFICIAL_READ", name = "Documents official read")
  @GetMapping("/{documentId}/download")
  public DocumentDownload download(
      @PathVariable("documentId") UUID documentId,
      @RequestParam(value = "disposition", defaultValue = "inline") String disposition) {
    return documentService.download(documentId, disposition);
  }

  @PreAuthorize("isAuthenticated()")
  @PublicEndpoint("Readable by any signed-in user; unchanged by ADR-0023.")
  @GetMapping("/{documentId}/applicant-download")
  public DocumentDownload applicantDownload(
      Authentication authentication,
      @PathVariable("documentId") UUID documentId,
      @RequestParam(value = "disposition", defaultValue = "inline") String disposition) {
    UUID applicantUserId = coreIdentityClient.syncCurrentUser(authentication).user().id();
    return documentService.applicantReceiptDownload(documentId, applicantUserId, disposition);
  }

  @PreAuthorize("isAuthenticated()")
  @PublicEndpoint("Readable by any signed-in user; unchanged by ADR-0023.")
  @GetMapping("/{documentId}/student-download")
  public DocumentDownload studentDownload(
      Authentication authentication,
      @PathVariable("documentId") UUID documentId,
      @RequestParam(value = "disposition", defaultValue = "inline") String disposition) {
    UUID studentUserId = coreIdentityClient.syncCurrentUser(authentication).user().id();
    return documentService.studentIdentityCardDownload(documentId, studentUserId, disposition);
  }

  @PreAuthorize("isAuthenticated()")
  @PublicEndpoint("Readable by any signed-in user; unchanged by ADR-0023.")
  @GetMapping("/{documentId}/registration-report-download")
  public DocumentDownload registrationReportDownload(
      Authentication authentication,
      @PathVariable("documentId") UUID documentId,
      @RequestParam(value = "disposition", defaultValue = "attachment") String disposition) {
    UUID requestingUserId =
        currentUserResolver
            .fromAuthentication(authentication)
            .orElseThrow(() -> new IllegalStateException("Authenticated user is required."))
            .auditUserId();
    return documentService.registrationReportDownload(documentId, requestingUserId, disposition);
  }

  @RequiresPermission(
      value = "DOCUMENTS_OFFICIAL_MANAGE",
      name = "Documents official manage",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/{documentId}/retry")
  public DocumentSummary retry(
      @PathVariable("documentId") UUID documentId, @Valid @RequestBody RetryDocument request) {
    return documentService.retry(documentId, request.expectedVersion());
  }
}
