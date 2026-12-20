package zw.ac.uz.emhare.documentsreporting.upload.api.controller;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import zw.ac.uz.emhare.common.security.permission.DeclaresPermissions;
import zw.ac.uz.emhare.common.security.permission.PermissionGroup;
import zw.ac.uz.emhare.common.security.permission.PublicEndpoint;
import zw.ac.uz.emhare.documentsreporting.infrastructure.persistence.DocumentRegister;
import zw.ac.uz.emhare.documentsreporting.infrastructure.persistence.DocumentRegister.Counts;
import zw.ac.uz.emhare.documentsreporting.infrastructure.persistence.DocumentRegister.Page;
import zw.ac.uz.emhare.documentsreporting.upload.*;
import zw.ac.uz.emhare.documentsreporting.upload.api.model.*;
import zw.ac.uz.emhare.documentsreporting.upload.api.model.UploadedDocumentResponses.RejectUploadedDocument;
import zw.ac.uz.emhare.documentsreporting.upload.api.model.UploadedDocumentResponses.UploadedDocumentDownload;
import zw.ac.uz.emhare.documentsreporting.upload.api.model.UploadedDocumentResponses.UploadedDocumentSummary;
import zw.ac.uz.emhare.documentsreporting.upload.api.model.UploadedDocumentResponses.VerifyUploadedDocument;
import zw.ac.uz.emhare.documentsreporting.upload.ocr.DocumentOcrService;
import zw.ac.uz.emhare.documentsreporting.upload.ocr.DocumentOcrViews.DocumentOcrExtractionSummary;

/**
 * @author Tinashe K
 */
@Validated
@PermissionGroup(code = "DOCUMENTS_APPLICATION_EVIDENCE", name = "Application evidence")
@RestController
@RequestMapping("/api/documents/uploads")
public class UploadedDocumentController {
  private final DocumentRegister register;
  private final UploadedDocumentService service;
  private final DocumentOcrService documentOcrService;

  public UploadedDocumentController(
      DocumentRegister register,
      UploadedDocumentService service,
      DocumentOcrService documentOcrService) {
    this.register = register;
    this.service = service;
    this.documentOcrService = documentOcrService;
  }

  @PreAuthorize("isAuthenticated()")
  @PublicEndpoint("Readable by any signed-in user; unchanged by ADR-0023.")
  @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  public UploadedDocumentSummary upload(
      @RequestParam("ownerType") @NotBlank String ownerType,
      @RequestParam("ownerId") @NotNull UUID ownerId,
      @RequestParam("documentTypeCode") @NotBlank String documentTypeCode,
      @RequestParam(name = "replacesDocumentId", required = false) UUID replacesDocumentId,
      @RequestParam("file") MultipartFile file) {
    return service.upload(ownerType, ownerId, documentTypeCode, replacesDocumentId, file);
  }

  @PreAuthorize("isAuthenticated()")
  @PublicEndpoint("Readable by any signed-in user; unchanged by ADR-0023.")
  @GetMapping(params = {"!ownerType", "!ownerId"})
  public Page<UploadedDocumentSummary> documents(
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "25") int size,
      @RequestParam Map<String, String> parameters) {
    return register.uploads(service.evidenceScope(), page, size, parameters);
  }

  @PreAuthorize("isAuthenticated()")
  @PublicEndpoint("Lists only evidence visible to the authenticated caller.")
  @GetMapping("/counts")
  public Counts counts() {
    return register.uploadCounts(service.evidenceScope());
  }

  @PreAuthorize("isAuthenticated()")
  @PublicEndpoint("Lists only evidence visible to the authenticated caller.")
  @GetMapping(params = {"ownerType", "!ids"})
  public Page<UploadedDocumentSummary> ownedDocuments(
      @RequestParam(name = "ownerType") String ownerType,
      @RequestParam(name = "ownerId") UUID ownerId,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "25") int size,
      @RequestParam Map<String, String> parameters) {
    return register.uploads(service.ownerScope(ownerType, ownerId), page, size, parameters);
  }

  @PreAuthorize("isAuthenticated()")
  @PublicEndpoint("Checks access to each requested attachment.")
  @GetMapping(params = {"ownerType", "ids"})
  public List<UploadedDocumentSummary> referencedDocuments(
      @RequestParam String ownerType, @RequestParam UUID ownerId, @RequestParam List<UUID> ids) {
    return service.documents(ownerType, ownerId, ids);
  }

  @PreAuthorize("isAuthenticated()")
  @PublicEndpoint("Readable by any signed-in user; unchanged by ADR-0023.")
  @GetMapping("/{documentId}/download")
  public UploadedDocumentDownload download(
      @PathVariable("documentId") UUID documentId,
      @RequestParam(name = "disposition", defaultValue = "attachment") String disposition) {
    return service.download(documentId, disposition);
  }

  @PreAuthorize("isAuthenticated()")
  @PublicEndpoint("Readable by any signed-in user; unchanged by ADR-0023.")
  @GetMapping("/{documentId}")
  public UploadedDocumentSummary document(@PathVariable("documentId") UUID documentId) {
    return service.document(documentId);
  }

  @PreAuthorize("isAuthenticated()")
  @PublicEndpoint("Readable by any signed-in user; unchanged by ADR-0023.")
  @GetMapping("/{documentId}/ocr-extraction")
  public DocumentOcrExtractionSummary extraction(@PathVariable("documentId") UUID documentId) {
    service.document(documentId);
    return documentOcrService.extraction(documentId);
  }

  @PreAuthorize("isAuthenticated()")
  @PublicEndpoint("Readable by any signed-in user; unchanged by ADR-0023.")
  @PostMapping("/{documentId}/ocr-extraction/retry")
  public DocumentOcrExtractionSummary retryExtraction(@PathVariable("documentId") UUID documentId) {
    service.document(documentId);
    return documentOcrService.retry(documentId);
  }

  @PreAuthorize("isAuthenticated()")
  @DeclaresPermissions({
    "DOCUMENTS_APPLICATION_EVIDENCE_VERIFY",
    "DOCUMENTS_RESEARCH_APPLICATION_EVIDENCE_VERIFY",
    "ADMISSIONS_APPLICATION_REVIEW"
  })
  @PostMapping("/{documentId}/verify")
  public UploadedDocumentSummary verify(
      @PathVariable("documentId") UUID documentId,
      @Valid @RequestBody VerifyUploadedDocument request) {
    return service.verify(documentId, request.expectedVersion(), request.comment());
  }

  @PreAuthorize("isAuthenticated()")
  @DeclaresPermissions({
    "DOCUMENTS_APPLICATION_EVIDENCE_VERIFY",
    "DOCUMENTS_RESEARCH_APPLICATION_EVIDENCE_VERIFY",
    "ADMISSIONS_APPLICATION_REVIEW"
  })
  @PostMapping("/{documentId}/reject")
  public UploadedDocumentSummary reject(
      @PathVariable("documentId") UUID documentId,
      @Valid @RequestBody RejectUploadedDocument request) {
    return service.reject(documentId, request.expectedVersion(), request.reason());
  }
}
