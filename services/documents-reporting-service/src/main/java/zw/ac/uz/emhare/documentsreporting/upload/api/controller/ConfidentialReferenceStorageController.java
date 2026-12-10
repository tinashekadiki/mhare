package zw.ac.uz.emhare.documentsreporting.upload.api.controller;

import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import zw.ac.uz.emhare.common.security.permission.PublicEndpoint;
import zw.ac.uz.emhare.documentsreporting.upload.UploadedDocumentService;
import zw.ac.uz.emhare.documentsreporting.upload.api.model.UploadedDocumentResponses.UploadedDocumentSummary;

/** Receives scanner-bound content only from the Admissions service account. @author Tinashe K */
@RestController
@RequestMapping("/api/documents/referee-invitations")
public class ConfidentialReferenceStorageController {
  private final UploadedDocumentService documents;

  public ConfidentialReferenceStorageController(UploadedDocumentService documents) {
    this.documents = documents;
  }

  @PublicEndpoint(
      "Service identity only. Admissions validates the invitation and records the referee's upload.")
  @PreAuthorize(
      "isAuthenticated() and principal.claims['azp'] == @environment.getProperty('emhare.documents.admissions-service-client-id') and principal.claims['preferred_username'] == 'service-account-' + principal.claims['azp']")
  @PostMapping(value = "/{invitationId}/letters", consumes = "multipart/form-data")
  public UploadedDocumentSummary storeLetter(
      @PathVariable UUID invitationId, @RequestPart("file") MultipartFile file) {
    return documents.storeRefereeLetter(invitationId, file);
  }
}
