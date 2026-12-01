package zw.ac.uz.emhare.documentsreporting.document.api.controller;

import jakarta.validation.Valid;
import java.util.List;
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
import zw.ac.uz.emhare.documentsreporting.document.*;
import zw.ac.uz.emhare.documentsreporting.document.api.model.*;
import zw.ac.uz.emhare.documentsreporting.document.api.model.DocumentResponses.DocumentDownload;
import zw.ac.uz.emhare.documentsreporting.document.api.model.DocumentResponses.DocumentSummary;
import zw.ac.uz.emhare.documentsreporting.document.api.model.DocumentResponses.RetryDocument;
import zw.ac.uz.emhare.documentsreporting.integration.CoreIdentityClient;

/**
 * @author Tinashe K
 */
@RestController
@RequestMapping("/api/documents")
public class OfficialDocumentController {

  private final OfficialDocumentService documentService;
  private final CoreIdentityClient coreIdentityClient;
  private final EmhareCurrentUserResolver currentUserResolver;

  public OfficialDocumentController(
      OfficialDocumentService documentService,
      CoreIdentityClient coreIdentityClient,
      EmhareCurrentUserResolver currentUserResolver) {
    this.documentService = documentService;
    this.coreIdentityClient = coreIdentityClient;
    this.currentUserResolver = currentUserResolver;
  }

  @GetMapping
  @PreAuthorize("@documentsRbac.has(authentication, 'DOCUMENTS_OFFICIAL_READ')")
  public List<DocumentSummary> documents() {
    return documentService.documents();
  }

  @GetMapping("/{documentId}/download")
  @PreAuthorize("@documentsRbac.has(authentication, 'DOCUMENTS_OFFICIAL_READ')")
  public DocumentDownload download(
      @PathVariable("documentId") UUID documentId,
      @RequestParam(value = "disposition", defaultValue = "inline") String disposition) {
    return documentService.download(documentId, disposition);
  }

  @GetMapping("/{documentId}/applicant-download")
  @PreAuthorize("isAuthenticated()")
  public DocumentDownload applicantDownload(
      Authentication authentication,
      @PathVariable("documentId") UUID documentId,
      @RequestParam(value = "disposition", defaultValue = "inline") String disposition) {
    UUID applicantUserId = coreIdentityClient.syncCurrentUser(authentication).user().id();
    return documentService.applicantOfferDownload(documentId, applicantUserId, disposition);
  }

  @GetMapping("/{documentId}/student-download")
  @PreAuthorize("isAuthenticated()")
  public DocumentDownload studentDownload(
      Authentication authentication,
      @PathVariable("documentId") UUID documentId,
      @RequestParam(value = "disposition", defaultValue = "inline") String disposition) {
    UUID studentUserId = coreIdentityClient.syncCurrentUser(authentication).user().id();
    return documentService.studentIdentityCardDownload(documentId, studentUserId, disposition);
  }

  @GetMapping("/{documentId}/registration-report-download")
  @PreAuthorize("isAuthenticated()")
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

  @PostMapping("/{documentId}/retry")
  @PreAuthorize("@documentsRbac.has(authentication, 'DOCUMENTS_OFFICIAL_MANAGE')")
  public DocumentSummary retry(
      @PathVariable("documentId") UUID documentId, @Valid @RequestBody RetryDocument request) {
    return documentService.retry(documentId, request.expectedVersion());
  }
}
